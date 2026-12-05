package com.jio.franklin.setup;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Crisp, zero-blur Android 17 TV Bluetooth remote pairing screen.
 * Always skippable via IR remote, HDMI-CEC, USB mouse, or keyboard.
 */
public class RemotePairingActivity extends Activity implements BleRemotePairManager.Listener {
    private static final String TAG = "FranklinRemoteUI";
    private static final long AUTO_FINISH_DELAY_MS = 1800L;
    private static final int REQ_BT_PERMS = 101;
    private static final String[] BT_PERMISSIONS = {
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
    };

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private BleRemotePairManager mPairManager;

    private View mPulseRingOuter;
    private View mPulseRingInner;
    private ImageView mSuccessBadge;
    private View mStatusDot;
    private TextView mStatusText;
    private TextView mSubtitleText;
    private LinearLayout mDevicesContainer;
    private View mDevicesSection;
    private Button mPrimaryButton;
    private Button mSkipButton;

    private ObjectAnimator mOuterPulseAnim;
    private ObjectAnimator mInnerPulseAnim;
    private boolean mConnected;
    private boolean mFinished;

    protected boolean isFirstBootSetup() {
        return false;
    }

    protected boolean shouldAbortCreate() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (shouldAbortCreate()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_remote_pairing);

        mPulseRingOuter = findViewById(R.id.pulse_ring_outer);
        mPulseRingInner = findViewById(R.id.pulse_ring_inner);
        mSuccessBadge = findViewById(R.id.success_badge);
        mStatusDot = findViewById(R.id.status_dot);
        mStatusText = findViewById(R.id.status_text);
        mSubtitleText = findViewById(R.id.subtitle_text);
        mDevicesContainer = findViewById(R.id.devices_container);
        mDevicesSection = findViewById(R.id.devices_section);
        mPrimaryButton = findViewById(R.id.btn_primary);
        mSkipButton = findViewById(R.id.btn_skip);

        mPrimaryButton.setOnClickListener(v -> {
            if (mConnected) {
                completeAndExit();
            } else {
                mPairManager.restartScan();
            }
        });

        mSkipButton.setText(isFirstBootSetup() ? R.string.action_skip : R.string.action_close);
        mSkipButton.setOnClickListener(v -> completeAndExit());

        // Focus Skip by default so IR / CEC / keyboard / mouse users can skip with one press
        mSkipButton.requestFocus();

        setupPulseAnimations();

        mPairManager = new BleRemotePairManager(this, this, isFirstBootSetup());
        startPairManagerWithPerms();
    }

    private void startPairManagerWithPerms() {
        boolean needGrant = false;
        for (String perm : BT_PERMISSIONS) {
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                needGrant = true;
                break;
            }
        }
        if (needGrant) {
            requestPermissions(BT_PERMISSIONS, REQ_BT_PERMS);
        } else if (mPairManager != null) {
            mPairManager.start();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BT_PERMS && !mFinished && mPairManager != null) {
            mPairManager.start();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacksAndMessages(null);
        stopPulseAnimations();
        if (mPairManager != null) {
            mPairManager.destroy();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (isFirstBootSetup()) {
                // Never exit first-boot HOME without marking setup complete (would loop);
                // instead focus Skip so pressing OK skips cleanly.
                if (mSkipButton != null) {
                    mSkipButton.requestFocus();
                }
                return true;
            }
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onStateChanged(BleRemotePairManager.State state, String deviceName, String detail) {
        if (mFinished) {
            return;
        }
        switch (state) {
            case ENABLING_BT:
                mConnected = false;
                startPulseAnimations();
                mSuccessBadge.setVisibility(View.GONE);
                mStatusDot.setBackgroundResource(R.drawable.dot_scanning);
                mStatusText.setText(R.string.status_enabling_bt);
                mPrimaryButton.setText(R.string.action_scan_again);
                break;

            case SCANNING:
                mConnected = false;
                startPulseAnimations();
                mSuccessBadge.setVisibility(View.GONE);
                mStatusDot.setBackgroundResource(R.drawable.dot_scanning);
                mStatusText.setText(R.string.status_scanning);
                mPrimaryButton.setText(R.string.action_scan_again);
                break;

            case FOUND:
                mStatusDot.setBackgroundResource(R.drawable.dot_active);
                mStatusText.setText(getString(R.string.status_found, safeName(deviceName)));
                break;

            case PAIRING:
                mStatusDot.setBackgroundResource(R.drawable.dot_active);
                mStatusText.setText(getString(R.string.status_pairing, safeName(deviceName)));
                break;

            case CONNECTING:
                mStatusDot.setBackgroundResource(R.drawable.dot_active);
                mStatusText.setText(getString(R.string.status_connecting, safeName(deviceName)));
                break;

            case CONNECTED:
                mConnected = true;
                stopPulseAnimations();
                mSuccessBadge.setVisibility(View.VISIBLE);
                mSuccessBadge.setScaleX(0.6f);
                mSuccessBadge.setScaleY(0.6f);
                mSuccessBadge.animate().scaleX(1f).scaleY(1f).setDuration(240).start();
                mStatusDot.setBackgroundResource(R.drawable.dot_connected);
                mStatusText.setText(getString(R.string.status_connected, safeName(deviceName)));
                mSubtitleText.setText(R.string.subtitle_connected);
                mPrimaryButton.setText(R.string.action_continue);
                mPrimaryButton.requestFocus();
                mHandler.postDelayed(this::completeAndExit, AUTO_FINISH_DELAY_MS);
                break;

            case ERROR:
                mConnected = false;
                mStatusDot.setBackgroundResource(R.drawable.dot_error);
                mStatusText.setText(detail != null ? detail : getString(R.string.status_error_generic));
                mPrimaryButton.setText(R.string.action_scan_again);
                break;

            default:
                break;
        }
    }

    @Override
    public void onDiscoveredRemotesChanged(List<BleRemotePairManager.DiscoveredRemote> remotes) {
        if (mFinished) {
            return;
        }
        mDevicesContainer.removeAllViews();
        int count = 0;
        for (BleRemotePairManager.DiscoveredRemote remote : remotes) {
            if (count >= 3) {
                break;
            }
            Button item = new Button(this, null, 0, R.style.Widget_FranklinSetup_DeviceButton);
            item.setText(remote.displayName + "  (" + remote.device.getAddress() + ")");
            item.setAllCaps(false);
            item.setOnClickListener(
                    v -> mPairManager.pairWithDevice(remote.device, remote.displayName, true));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = getResources().getDimensionPixelSize(R.dimen.device_item_gap);
            mDevicesContainer.addView(item, lp);
            count++;
        }
        mDevicesSection.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
    }

    protected void completeAndExit() {
        if (mFinished) {
            return;
        }
        mFinished = true;
        mHandler.removeCallbacksAndMessages(null);
        if (mPairManager != null) {
            mPairManager.destroy();
            mPairManager = null;
        }
        if (isFirstBootSetup()) {
            markSetupCompleteAndDisableWizard();
        }
        finish();
    }

    private boolean hasNextSetupWizard() {
        Intent sw = new Intent(Intent.ACTION_MAIN);
        sw.addCategory(Intent.CATEGORY_SETUP_WIZARD);
        List<ResolveInfo> list = getPackageManager().queryIntentActivities(sw, 0);
        if (list == null) {
            return false;
        }
        for (ResolveInfo ri : list) {
            if (ri.activityInfo != null && !getPackageName().equals(ri.activityInfo.packageName)) {
                return true;
            }
        }
        return false;
    }

    private void markSetupCompleteAndDisableWizard() {
        boolean handoffToNextWizard = hasNextSetupWizard();
        if (!handoffToNextWizard) {
            try {
                Settings.Global.putInt(getContentResolver(), Settings.Global.DEVICE_PROVISIONED, 1);
                Settings.Secure.putInt(getContentResolver(), Settings.Secure.USER_SETUP_COMPLETE, 1);
                Settings.Secure.putInt(getContentResolver(), "tv_user_setup_complete", 1);
            } catch (Throwable t) {
                Log.e(TAG, "Failed writing setup completion settings", t);
            }
        } else {
            Log.i(TAG, "Handing off first-boot setup to next SetupWizard");
        }

        try {
            PackageManager pm = getPackageManager();
            pm.setComponentEnabledSetting(
                    new ComponentName(this, SetupActivity.class),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
        } catch (Throwable t) {
            Log.e(TAG, "Failed disabling SetupActivity", t);
        }

        Intent next = new Intent(Intent.ACTION_MAIN);
        next.addCategory(handoffToNextWizard ? Intent.CATEGORY_SETUP_WIZARD : Intent.CATEGORY_HOME);
        next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            startActivity(next);
        } catch (Throwable t) {
            Log.w(TAG, "Could not launch next activity explicitly", t);
        }
    }

    private void setupPulseAnimations() {
        mOuterPulseAnim = ObjectAnimator.ofPropertyValuesHolder(
                mPulseRingOuter,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.85f, 1.18f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.85f, 1.18f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.45f, 0.0f));
        mOuterPulseAnim.setDuration(2200);
        mOuterPulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        mOuterPulseAnim.setInterpolator(new AccelerateDecelerateInterpolator());

        mInnerPulseAnim = ObjectAnimator.ofPropertyValuesHolder(
                mPulseRingInner,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.90f, 1.10f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.90f, 1.10f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.65f, 0.12f));
        mInnerPulseAnim.setDuration(2200);
        mInnerPulseAnim.setStartDelay(550);
        mInnerPulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        mInnerPulseAnim.setInterpolator(new AccelerateDecelerateInterpolator());
    }

    private void startPulseAnimations() {
        mPulseRingOuter.setVisibility(View.VISIBLE);
        mPulseRingInner.setVisibility(View.VISIBLE);
        if (mOuterPulseAnim != null && !mOuterPulseAnim.isStarted()) {
            mOuterPulseAnim.start();
        }
        if (mInnerPulseAnim != null && !mInnerPulseAnim.isStarted()) {
            mInnerPulseAnim.start();
        }
    }

    private void stopPulseAnimations() {
        if (mOuterPulseAnim != null) {
            mOuterPulseAnim.cancel();
        }
        if (mInnerPulseAnim != null) {
            mInnerPulseAnim.cancel();
        }
        if (mPulseRingOuter != null) {
            mPulseRingOuter.setVisibility(View.INVISIBLE);
        }
        if (mPulseRingInner != null) {
            mPulseRingInner.setVisibility(View.INVISIBLE);
        }
    }

    private String safeName(String name) {
        return name != null ? name : getString(R.string.default_remote_name);
    }
}
