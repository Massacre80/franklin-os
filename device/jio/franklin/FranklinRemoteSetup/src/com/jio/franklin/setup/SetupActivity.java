package com.jio.franklin.setup;

import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * First-boot Setup Wizard activity (HOME + SETUP_WIZARD priority 999).
 * Immediately disables itself without starting BLE if setup was already completed.
 */
public class SetupActivity extends RemotePairingActivity {

    @Override
    protected boolean isFirstBootSetup() {
        return true;
    }

    @Override
    protected boolean shouldAbortCreate() {
        boolean alreadySetup = Settings.Secure.getInt(
                getContentResolver(), Settings.Secure.USER_SETUP_COMPLETE, 0) == 1;
        if (alreadySetup) {
            getPackageManager().setComponentEnabledSetting(
                    new ComponentName(this, SetupActivity.class),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
            return true;
        }
        return false;
    }
}
