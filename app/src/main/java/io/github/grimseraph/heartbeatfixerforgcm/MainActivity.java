package io.github.grimseraph.heartbeatfixerforgcm;

import android.app.AlarmManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.CompoundButton;
import android.widget.Toast;

import java.util.Locale;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;

public class MainActivity extends AppCompatActivity implements CompoundButton.OnCheckedChangeListener {
    private MaterialSwitch mSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mSwitch = findViewById(R.id.fixer_switch);

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(R.id.container, new SettingsFragment())
                    .commit();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Sync the switch without triggering the listener when returning
        // from system settings screens.
        mSwitch.setOnCheckedChangeListener(null);
        mSwitch.setChecked(HeartbeatFixerUtils.isHeartbeatFixerEnabled(this));
        mSwitch.setOnCheckedChangeListener(this);
    }

    @Override
    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
        HeartbeatFixerUtils.setHeartbeatFixerEnabled(this, isChecked);
        toastHeartbeatFixerState(isChecked);
        if (isChecked && !HeartbeatFixerUtils.canScheduleExactAlarms(this)) {
            requestExactAlarmPermission();
        }
    }

    private void toastHeartbeatFixerState(boolean enabled) {
        final int msgResId = enabled ? R.string.toast_heartbeat_fixer_on : R.string.toast_heartbeat_fixer_off;
        Snackbar.make(findViewById(R.id.container), msgResId, Snackbar.LENGTH_SHORT).show();
    }

    private void requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Snackbar.make(findViewById(R.id.container), R.string.snackbar_exact_alarm_needed, Snackbar.LENGTH_LONG)
                    .setAction(R.string.action_grant, v -> startActivity(
                            new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:" + getPackageName()))))
                    .show();
        }
    }

    public static class SettingsFragment extends PreferenceFragmentCompat implements
            SharedPreferences.OnSharedPreferenceChangeListener {
        public static final String PREF_GCM_HEARTBEAT_INTERVAL_WIFI = "pref_gcm_heartbeat_interval_wifi";
        public static final String PREF_GCM_HEARTBEAT_INTERVAL_MOBILE = "pref_gcm_heartbeat_interval_mobile";
        public static final String PREF_EXACT_ALARM = "pref_exact_alarm";
        public static final String PREF_BATTERY_OPTIMIZATION = "pref_battery_optimization";
        public static final String PREF_FCM_DIAGNOSTICS = "pref_fcm_diagnostics";
        public static final String PREF_AUTOSTART_SETTINGS = "pref_autostart_settings";

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.preferences, rootKey);

            ListPreference intervalWifi = findPreference(PREF_GCM_HEARTBEAT_INTERVAL_WIFI);
            ListPreference intervalMobile = findPreference(PREF_GCM_HEARTBEAT_INTERVAL_MOBILE);
            if (intervalWifi != null) {
                intervalWifi.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            }
            if (intervalMobile != null) {
                intervalMobile.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
            }

            Preference exactAlarm = findPreference(PREF_EXACT_ALARM);
            if (exactAlarm != null) {
                exactAlarm.setOnPreferenceClickListener(preference -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + requireContext().getPackageName())));
                    }
                    return true;
                });
            }

            Preference batteryOptimization = findPreference(PREF_BATTERY_OPTIMIZATION);
            if (batteryOptimization != null) {
                batteryOptimization.setOnPreferenceClickListener(preference -> {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    return true;
                });
            }

            Preference fcmDiagnostics = findPreference(PREF_FCM_DIAGNOSTICS);
            if (fcmDiagnostics != null) {
                fcmDiagnostics.setOnPreferenceClickListener(preference -> {
                    openFcmDiagnostics();
                    return true;
                });
            }

            Preference autostartSettings = findPreference(PREF_AUTOSTART_SETTINGS);
            if (autostartSettings != null) {
                autostartSettings.setOnPreferenceClickListener(preference -> {
                    openAutostartSettings();
                    return true;
                });
            }
        }

        @Override
        public void onResume() {
            super.onResume();
            updatePermissionStates();
            getPreferenceScreen().getSharedPreferences().registerOnSharedPreferenceChangeListener(this);
        }

        @Override
        public void onPause() {
            super.onPause();
            getPreferenceScreen().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(this);
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
            if (PREF_GCM_HEARTBEAT_INTERVAL_WIFI.equals(key)
                    || PREF_GCM_HEARTBEAT_INTERVAL_MOBILE.equals(key)) {
                sendHeartbeatRequestIfAllows();
            }
        }

        private void updatePermissionStates() {
            Context context = requireContext();

            Preference exactAlarm = findPreference(PREF_EXACT_ALARM);
            if (exactAlarm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                    boolean granted = alarmManager != null && alarmManager.canScheduleExactAlarms();
                    exactAlarm.setSummary(granted
                            ? R.string.pref_exact_alarm_summary_granted
                            : R.string.pref_exact_alarm_summary_denied);
                    exactAlarm.setEnabled(!granted);
                } else {
                    exactAlarm.setVisible(false);
                }
            }

            Preference batteryOptimization = findPreference(PREF_BATTERY_OPTIMIZATION);
            if (batteryOptimization != null) {
                PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                boolean ignoring = powerManager != null && powerManager.isIgnoringBatteryOptimizations(context.getPackageName());
                batteryOptimization.setSummary(ignoring
                        ? R.string.pref_battery_optimization_summary_ignored
                        : R.string.pref_battery_optimization_summary_optimized);
            }

            Preference autostart = findPreference(PREF_AUTOSTART_SETTINGS);
            if (autostart != null) {
                autostart.setSummary(isXiaomiFamily()
                        ? R.string.pref_autostart_settings_summary_xiaomi
                        : R.string.pref_autostart_settings_summary_generic);
            }
        }

        private void openFcmDiagnostics() {
            Context context = requireContext();
            String[] knownActivities = {
                    "com.google.android.gms.gcm.GcmDiagnostics",
                    "com.google.android.gms.gtalkservice.diagnostics.GTalkServiceDiagnostics"
            };
            for (String className : knownActivities) {
                if (startGmsActivity(context, className)) return;
            }

            try {
                PackageManager pm = context.getPackageManager();
                PackageInfo info = pm.getPackageInfo("com.google.android.gms", PackageManager.GET_ACTIVITIES);
                if (info.activities != null) {
                    for (ActivityInfo activity : info.activities) {
                        String name = activity.name;
                        if (name == null) continue;
                        String lower = name.toLowerCase(Locale.ROOT);
                        if ((lower.contains("gcm") || lower.contains("fcm") || lower.contains("gtalk"))
                                && lower.contains("diagnostic")) {
                            if (startGmsActivity(context, name)) return;
                        }
                    }
                }
            } catch (Throwable ignored) {}

            Toast.makeText(context, R.string.toast_fcm_diagnostics_not_found, Toast.LENGTH_SHORT).show();
        }

        private static boolean startGmsActivity(Context context, String className) {
            try {
                Intent intent = new Intent();
                intent.setClassName("com.google.android.gms", className);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                context.startActivity(intent);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        private void openAutostartSettings() {
            Context context = requireContext();
            PackageManager pm = context.getPackageManager();

            Intent miuiIntent = new Intent("miui.intent.action.OP_AUTO_START");
            miuiIntent.addCategory(Intent.CATEGORY_DEFAULT);
            miuiIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (miuiIntent.resolveActivity(pm) != null) {
                try {
                    context.startActivity(miuiIntent);
                    return;
                } catch (Throwable ignored) {}
            }

            Intent explicitMiui = new Intent();
            explicitMiui.setComponent(new ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
            ));
            explicitMiui.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (explicitMiui.resolveActivity(pm) != null) {
                try {
                    context.startActivity(explicitMiui);
                    return;
                } catch (Throwable ignored) {}
            }

            try {
                Intent detailsIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                detailsIntent.setData(Uri.parse("package:" + context.getPackageName()));
                detailsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(detailsIntent);
            } catch (Throwable t) {
                try {
                    context.startActivity(new Intent(Settings.ACTION_APPLICATION_SETTINGS));
                } catch (Throwable ignored) {}
            }
        }

        private static boolean isXiaomiFamily() {
            String man = Build.MANUFACTURER;
            String brand = Build.BRAND;
            return (man != null && man.equalsIgnoreCase("Xiaomi"))
                    || (brand != null && (brand.equalsIgnoreCase("Xiaomi")
                    || brand.equalsIgnoreCase("Redmi")
                    || brand.equalsIgnoreCase("POCO")));
        }

        private void sendHeartbeatRequestIfAllows() {
            Context context = requireContext();
            if (HeartbeatFixerUtils.isHeartbeatFixerEnabled(context)) {
                HeartbeatFixerUtils.sendHeartbeatRequest(context);
            }
        }
    }
}
