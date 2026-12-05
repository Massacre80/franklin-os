package com.jio.franklin.setup;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidHost;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.text.TextUtils;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Self-contained BLE HOGP (0x1812) remote discovery, bonding, and HID connection manager
 * for Jio JHSD200 ("franklin").
 *
 * Edge cases handled:
 * - Cold first-boot BT startup race (retries scanner acquisition with bounded backoff).
 * - Already-connected Jio BLE remote detected via HID_HOST proxy before scanning.
 * - Stale bond recovery (if an already-bonded remote advertises in pairing mode after 7+9 reset,
 *   removes the stale bond first and waits for BOND_NONE before calling createBond(TRANSPORT_LE)).
 * - Suppresses system JustWorks pairing dialog for our target remote without touching unrelated BT devices.
 * - Advances to CONNECTED only once HID_HOST reaches STATE_CONNECTED.
 */
public class BleRemotePairManager {
    private static final String TAG = "FranklinRemotePair";

    private static final ParcelUuid HOGP_SERVICE_UUID =
            ParcelUuid.fromString("00001812-0000-1000-8000-00805f9b34fb");

    private static final String JIO_REMOTE_NAME = "JIO BLE Remote";
    private static final Set<String> JIO_RCU_OUIS = new HashSet<>(Arrays.asList(
            "54:A9:C8",
            "60:74:B1",
            "D4:B8:FF",
            "18:46:44",
            "00:E0:46",
            "00:E0:4C"
    ));

    private static final long HID_CONNECT_DELAY_MS = 250L;
    private static final long STALE_BOND_RETRY_DELAY_MS = 1800L;
    private static final long BOND_TIMEOUT_MS = 22000L;
    private static final int MAX_SCAN_INIT_RETRIES = 6;

    public enum State {
        IDLE,
        ENABLING_BT,
        SCANNING,
        FOUND,
        PAIRING,
        CONNECTING,
        CONNECTED,
        ERROR
    }

    public static final class DiscoveredRemote {
        public final BluetoothDevice device;
        public final String displayName;
        public final boolean isJioRemote;
        public final int rssi;

        DiscoveredRemote(BluetoothDevice device, String displayName, boolean isJioRemote, int rssi) {
            this.device = device;
            this.displayName = displayName;
            this.isJioRemote = isJioRemote;
            this.rssi = rssi;
        }
    }

    public interface Listener {
        void onStateChanged(State state, String deviceName, String detail);
        void onDiscoveredRemotesChanged(List<DiscoveredRemote> remotes);
    }

    private final Context mContext;
    private final Listener mListener;
    private final boolean mCheckExistingOnStart;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final BluetoothAdapter mAdapter;
    private final Map<String, DiscoveredRemote> mDiscovered = new LinkedHashMap<>();

    private BluetoothHidHost mHidHost;
    private BluetoothLeScanner mScanner;
    private BluetoothDevice mTargetDevice;
    private String mTargetName;
    private boolean mScanning;
    private boolean mReceiversRegistered;
    private boolean mWaitingUnbondBeforePair;
    private boolean mRetriedStaleBond;
    private boolean mAutoPairTriggered;
    private boolean mDestroyed;
    private int mScanInitRetries;

    private final Runnable mBondTimeoutRunnable = () -> {
        if (mTargetDevice != null && !mDestroyed) {
            Log.w(TAG, "Pairing/connection timed out for " + mTargetDevice.getAddress());
            mTargetDevice = null;
            mTargetName = null;
            mWaitingUnbondBeforePair = false;
            mAutoPairTriggered = false;
            notifyState(State.ERROR, null,
                    "Timed out. Hold Back + Home (3s) or 7 + 9 (5s) and try again.");
            mHandler.postDelayed(this::startScanning, 2500L);
        }
    };

    private final BluetoothProfile.ServiceListener mHidProfileListener =
            new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    if (profile != BluetoothProfile.HID_HOST || mDestroyed) {
                        return;
                    }
                    mHidHost = (BluetoothHidHost) proxy;
                    Log.i(TAG, "HID_HOST profile proxy connected");

                    if (mCheckExistingOnStart && mTargetDevice == null) {
                        List<BluetoothDevice> connected = mHidHost.getConnectedDevices();
                        if (connected != null) {
                            for (BluetoothDevice dev : connected) {
                                if (isJioRemote(dev.getName(), dev.getAddress())) {
                                    Log.i(TAG, "Jio BLE remote already HID-connected: " + dev.getAddress());
                                    stopScanning();
                                    String name = !TextUtils.isEmpty(dev.getName())
                                            ? dev.getName() : JIO_REMOTE_NAME;
                                    notifyState(State.CONNECTED, name, null);
                                    return;
                                }
                            }
                        }
                    }

                    if (mTargetDevice != null
                            && !mWaitingUnbondBeforePair
                            && mTargetDevice.getBondState() == BluetoothDevice.BOND_BONDED) {
                        connectHid(mTargetDevice);
                    }
                }

                @Override
                public void onServiceDisconnected(int profile) {
                    if (profile == BluetoothProfile.HID_HOST) {
                        mHidHost = null;
                    }
                }
            };

    private final ScanCallback mScanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            if (mDestroyed || result == null || result.getDevice() == null) {
                return;
            }
            BluetoothDevice dev = result.getDevice();
            String addr = dev.getAddress();
            if (TextUtils.isEmpty(addr) || dev.getBondState() == BluetoothDevice.BOND_BONDING) {
                return;
            }

            ScanRecord record = result.getScanRecord();
            String name = dev.getName();
            if (TextUtils.isEmpty(name) && record != null) {
                name = record.getDeviceName();
            }
            boolean isJio = isJioRemote(name, addr);
            String displayName = !TextUtils.isEmpty(name)
                    ? name
                    : (isJio ? JIO_REMOTE_NAME : ("Bluetooth Remote (" + addr + ")"));

            boolean changed = !mDiscovered.containsKey(addr);
            mDiscovered.put(addr, new DiscoveredRemote(dev, displayName, isJio, result.getRssi()));
            if (changed) {
                Log.i(TAG, "Discovered HOGP remote: " + displayName + " [" + addr
                        + "] rssi=" + result.getRssi() + " jio=" + isJio);
                mListener.onDiscoveredRemotesChanged(new ArrayList<>(mDiscovered.values()));
            }

            if (isJio && !mAutoPairTriggered && mTargetDevice == null) {
                mAutoPairTriggered = true;
                pairWithDevice(dev, displayName, true);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            Log.e(TAG, "BLE scan failed: errorCode=" + errorCode);
            mScanning = false;
            if (errorCode == SCAN_FAILED_ALREADY_STARTED) {
                mScanning = true;
                return;
            }
            if (mScanInitRetries < MAX_SCAN_INIT_RETRIES && !mDestroyed) {
                mScanInitRetries++;
                mHandler.postDelayed(BleRemotePairManager.this::startScanning, 1000L);
            } else {
                notifyState(State.ERROR, null, "Bluetooth scan error (" + errorCode + ")");
            }
        }
    };

    private final BroadcastReceiver mBtReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (mDestroyed || intent == null || intent.getAction() == null) {
                return;
            }
            String action = intent.getAction();
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                int btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                if (btState == BluetoothAdapter.STATE_ON) {
                    mScanInitRetries = 0;
                    bindHidProxy();
                    mHandler.postDelayed(BleRemotePairManager.this::startScanning, 400L);
                }
            } else if (BluetoothDevice.ACTION_PAIRING_REQUEST.equals(action)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (dev != null && mTargetDevice != null
                        && dev.getAddress().equals(mTargetDevice.getAddress())) {
                    try {
                        dev.setPairingConfirmation(true);
                    } catch (Throwable ignored) {
                    }
                    if (isOrderedBroadcast()) {
                        abortBroadcast();
                    }
                }
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (dev == null || mTargetDevice == null
                        || !dev.getAddress().equals(mTargetDevice.getAddress())) {
                    return;
                }
                int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE);
                int prev = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.BOND_NONE);
                Log.i(TAG, "Bond state for " + dev.getAddress() + ": " + prev + " -> " + state);

                if (state == BluetoothDevice.BOND_NONE && mWaitingUnbondBeforePair) {
                    mWaitingUnbondBeforePair = false;
                    Log.i(TAG, "Stale bond cleared for " + dev.getAddress() + ", starting fresh LE bond");
                    mHandler.postDelayed(() -> startBond(dev), 300L);
                    return;
                }

                if (state == BluetoothDevice.BOND_BONDING) {
                    notifyState(State.PAIRING, mTargetName, null);
                } else if (state == BluetoothDevice.BOND_BONDED) {
                    notifyState(State.CONNECTING, mTargetName, null);
                    mHandler.postDelayed(() -> connectHid(dev), HID_CONNECT_DELAY_MS);
                } else if (state == BluetoothDevice.BOND_NONE && prev == BluetoothDevice.BOND_BONDING) {
                    mHandler.removeCallbacks(mBondTimeoutRunnable);
                    if (!mRetriedStaleBond) {
                        mRetriedStaleBond = true;
                        Log.w(TAG, "Bond failed, retrying once for " + dev.getAddress());
                        mHandler.postDelayed(() -> startBond(dev), STALE_BOND_RETRY_DELAY_MS);
                    } else {
                        mTargetDevice = null;
                        mTargetName = null;
                        mAutoPairTriggered = false;
                        notifyState(State.ERROR, null,
                                "Pairing failed. Reset remote with 7 + 9 (5s) and retry.");
                        mHandler.postDelayed(() -> {
                            if (!mDestroyed) {
                                startScanning();
                            }
                        }, 2500L);
                    }
                }
            } else if (BluetoothHidHost.ACTION_CONNECTION_STATE_CHANGED.equals(action)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (dev == null) {
                    return;
                }
                int connState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE,
                        BluetoothProfile.STATE_DISCONNECTED);
                boolean matchesTarget = mTargetDevice != null
                        && dev.getAddress().equals(mTargetDevice.getAddress());
                boolean isJio = isJioRemote(dev.getName(), dev.getAddress());
                if (connState == BluetoothProfile.STATE_CONNECTED && (matchesTarget || isJio)) {
                    Log.i(TAG, "HID_HOST connected: " + dev.getAddress());
                    mHandler.removeCallbacks(mBondTimeoutRunnable);
                    stopScanning();
                    String connectedName = mTargetName != null ? mTargetName
                            : (!TextUtils.isEmpty(dev.getName()) ? dev.getName() : JIO_REMOTE_NAME);
                    notifyState(State.CONNECTED, connectedName, null);
                }
            }
        }
    };

    public BleRemotePairManager(Context context, Listener listener, boolean checkExistingOnStart) {
        mContext = context.getApplicationContext();
        mListener = listener;
        mCheckExistingOnStart = checkExistingOnStart;
        BluetoothManager bm = mContext.getSystemService(BluetoothManager.class);
        mAdapter = bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
    }

    public void start() {
        registerReceivers();
        if (mAdapter == null) {
            notifyState(State.ERROR, null, "Bluetooth hardware unavailable.");
            return;
        }
        int btState = mAdapter.getState();
        if (btState != BluetoothAdapter.STATE_ON) {
            notifyState(State.ENABLING_BT, null, null);
            if (btState != BluetoothAdapter.STATE_TURNING_ON) {
                mAdapter.enable();
            }
            return;
        }
        bindHidProxy();
        startScanning();
    }

    public void restartScan() {
        mHandler.removeCallbacks(mBondTimeoutRunnable);
        mTargetDevice = null;
        mTargetName = null;
        mWaitingUnbondBeforePair = false;
        mRetriedStaleBond = false;
        mAutoPairTriggered = false;
        mScanInitRetries = 0;
        mDiscovered.clear();
        mListener.onDiscoveredRemotesChanged(Collections.emptyList());
        stopScanning();
        if (mAdapter != null && !mAdapter.isEnabled()) {
            notifyState(State.ENABLING_BT, null, null);
            mAdapter.enable();
            return;
        }
        startScanning();
    }

    public void pairWithDevice(BluetoothDevice device, String displayName, boolean fromActiveAdv) {
        if (mDestroyed || device == null) {
            return;
        }
        stopScanning();
        mTargetDevice = device;
        mTargetName = displayName;
        mRetriedStaleBond = false;
        mWaitingUnbondBeforePair = false;
        notifyState(State.FOUND, displayName, null);

        mHandler.removeCallbacks(mBondTimeoutRunnable);
        mHandler.postDelayed(mBondTimeoutRunnable, BOND_TIMEOUT_MS);

        if (device.getBondState() == BluetoothDevice.BOND_BONDED) {
            if (fromActiveAdv) {
                // Remote is actively advertising HOGP (e.g. user reset it with 7+9),
                // so the host-side bond is stale. Remove bond first, then pair cleanly.
                Log.i(TAG, "Clearing stale bond for actively advertising remote " + device.getAddress());
                notifyState(State.PAIRING, displayName, null);
                mWaitingUnbondBeforePair = true;
                if (!device.removeBond()) {
                    mWaitingUnbondBeforePair = false;
                    mHandler.postDelayed(() -> startBond(device), STALE_BOND_RETRY_DELAY_MS);
                }
            } else {
                notifyState(State.CONNECTING, displayName, null);
                connectHid(device);
            }
        } else {
            notifyState(State.PAIRING, displayName, null);
            startBond(device);
        }
    }

    public void destroy() {
        mDestroyed = true;
        mHandler.removeCallbacksAndMessages(null);
        stopScanning();
        if (mReceiversRegistered) {
            try {
                mContext.unregisterReceiver(mBtReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mReceiversRegistered = false;
        }
        if (mAdapter != null && mHidHost != null) {
            mAdapter.closeProfileProxy(BluetoothProfile.HID_HOST, mHidHost);
            mHidHost = null;
        }
    }

    private void registerReceivers() {
        if (mReceiversRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        filter.addAction(BluetoothDevice.ACTION_PAIRING_REQUEST);
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        filter.addAction(BluetoothHidHost.ACTION_CONNECTION_STATE_CHANGED);
        filter.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY);
        mContext.registerReceiver(mBtReceiver, filter, Context.RECEIVER_EXPORTED);
        mReceiversRegistered = true;
    }

    private void bindHidProxy() {
        if (mAdapter != null && mHidHost == null) {
            mAdapter.getProfileProxy(mContext, mHidProfileListener, BluetoothProfile.HID_HOST);
        }
    }

    private void startScanning() {
        if (mDestroyed || mAdapter == null || !mAdapter.isEnabled() || mScanning) {
            return;
        }
        mScanner = mAdapter.getBluetoothLeScanner();
        if (mScanner == null) {
            if (mScanInitRetries < MAX_SCAN_INIT_RETRIES) {
                mScanInitRetries++;
                long delayMs = 500L * mScanInitRetries;
                Log.i(TAG, "BLE scanner not ready yet, retry " + mScanInitRetries + " in " + delayMs + "ms");
                notifyState(State.ENABLING_BT, null, null);
                mHandler.postDelayed(this::startScanning, delayMs);
            } else {
                notifyState(State.ERROR, null, "BLE scanner unavailable. You can skip and pair later.");
            }
            return;
        }
        ScanFilter hogpFilter = new ScanFilter.Builder()
                .setServiceUuid(HOGP_SERVICE_UUID)
                .build();
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .build();
        try {
            mScanner.startScan(Collections.singletonList(hogpFilter), settings, mScanCallback);
            mScanning = true;
            mScanInitRetries = 0;
            Log.i(TAG, "Started BLE HOGP scan (0x1812)");
            notifyState(State.SCANNING, null, null);
        } catch (Throwable t) {
            Log.e(TAG, "Failed to start BLE scan", t);
            if (mScanInitRetries < MAX_SCAN_INIT_RETRIES) {
                mScanInitRetries++;
                mHandler.postDelayed(this::startScanning, 1000L);
            } else {
                notifyState(State.ERROR, null, "Unable to start Bluetooth scan.");
            }
        }
    }

    private void stopScanning() {
        if (mScanning && mScanner != null && mAdapter != null && mAdapter.isEnabled()) {
            try {
                mScanner.stopScan(mScanCallback);
            } catch (Throwable ignored) {
            }
        }
        mScanning = false;
    }

    private void startBond(BluetoothDevice device) {
        if (mDestroyed || device == null) {
            return;
        }
        boolean ok = device.createBond(BluetoothDevice.TRANSPORT_LE);
        if (!ok && device.getBondState() == BluetoothDevice.BOND_BONDED && !mRetriedStaleBond) {
            mRetriedStaleBond = true;
            mWaitingUnbondBeforePair = true;
            Log.w(TAG, "Removing stale bond for " + device.getAddress() + " before retry");
            if (!device.removeBond()) {
                mWaitingUnbondBeforePair = false;
                mHandler.postDelayed(() -> {
                    if (!mDestroyed) {
                        device.createBond(BluetoothDevice.TRANSPORT_LE);
                    }
                }, STALE_BOND_RETRY_DELAY_MS);
            }
        } else if (!ok) {
            Log.w(TAG, "createBond returned false for " + device.getAddress());
        }
    }

    private void connectHid(BluetoothDevice device) {
        if (mDestroyed || device == null) {
            return;
        }
        if (mHidHost == null) {
            bindHidProxy();
            return;
        }
        if (mHidHost.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED) {
            mHandler.removeCallbacks(mBondTimeoutRunnable);
            notifyState(State.CONNECTED, mTargetName, null);
            return;
        }
        try {
            mHidHost.setConnectionPolicy(device, BluetoothProfile.CONNECTION_POLICY_ALLOWED);
            mHidHost.connect(device);
            Log.i(TAG, "Requested HID_HOST connect for " + device.getAddress());
        } catch (Throwable t) {
            Log.e(TAG, "HID connect error", t);
        }
    }

    private static boolean isJioRemote(String name, String address) {
        if (!TextUtils.isEmpty(name)) {
            String trimmed = name.trim();
            if (JIO_REMOTE_NAME.equalsIgnoreCase(trimmed)
                    || trimmed.toUpperCase(Locale.US).startsWith("JIO")) {
                return true;
            }
        }
        if (!TextUtils.isEmpty(address) && address.length() >= 8) {
            String oui = address.substring(0, 8).toUpperCase(Locale.US);
            return JIO_RCU_OUIS.contains(oui);
        }
        return false;
    }

    private void notifyState(State state, String deviceName, String detail) {
        mHandler.post(() -> {
            if (!mDestroyed) {
                mListener.onStateChanged(state, deviceName, detail);
            }
        });
    }
}
