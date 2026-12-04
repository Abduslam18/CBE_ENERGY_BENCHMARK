package com.omaralmukhtar.cbebenchmark.metrics;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/**
 * Inspects device experimental isolation conditions (Airplane mode, charging state,
 * screen brightness, thermal throttling status) for reproducible mobile energy benchmarks.
 */
public final class EnvironmentMonitor {

    private EnvironmentMonitor() {
    }

    public static final class IsolationStatus {
        public final String deviceModel;
        public final String androidVersion;
        public final String primaryAbi;
        public final boolean airplaneModeOn;
        public final boolean isCharging;
        public final int batteryLevelPct;
        public final double batteryTempC;
        public final int batteryVoltageMv;
        public final double instantCurrentMa;
        public final int screenBrightness;
        public final int thermalStatus;
        public final String thermalStatusLabel;

        public IsolationStatus(
                String deviceModel,
                String androidVersion,
                String primaryAbi,
                boolean airplaneModeOn,
                boolean isCharging,
                int batteryLevelPct,
                double batteryTempC,
                int batteryVoltageMv,
                double instantCurrentMa,
                int screenBrightness,
                int thermalStatus,
                String thermalStatusLabel
        ) {
            this.deviceModel = deviceModel;
            this.androidVersion = androidVersion;
            this.primaryAbi = primaryAbi;
            this.airplaneModeOn = airplaneModeOn;
            this.isCharging = isCharging;
            this.batteryLevelPct = batteryLevelPct;
            this.batteryTempC = batteryTempC;
            this.batteryVoltageMv = batteryVoltageMv;
            this.instantCurrentMa = instantCurrentMa;
            this.screenBrightness = screenBrightness;
            this.thermalStatus = thermalStatus;
            this.thermalStatusLabel = thermalStatusLabel;
        }
    }

    public static IsolationStatus inspect(Context context) {
        String model = Build.MANUFACTURER + " " + Build.MODEL;
        String os = "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
        String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                ? Build.SUPPORTED_ABIS[0] : "unknown";

        boolean airplaneMode = false;
        try {
            airplaneMode = Settings.Global.getInt(
                    context.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
        } catch (Exception ignored) {
        }

        int brightness = -1;
        try {
            brightness = Settings.System.getInt(
                    context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, -1);
        } catch (Exception ignored) {
        }

        Intent batteryIntent = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int status = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1) : -1;
        int plugged = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) : 0;
        boolean charging = plugged != 0
                || status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;

        int level = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
        int scale = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
        int levelPct = (level >= 0 && scale > 0) ? (int) ((level * 100f) / scale) : -1;

        int rawVoltage = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) : 0;
        int voltageMv = normalizeVoltageMv(rawVoltage);

        int rawTemp = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) : 0;
        double tempC = rawTemp / 10.0;

        double currentMa = 0.0;
        BatteryManager bm = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
        if (bm != null) {
            long ua = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (ua == Long.MIN_VALUE || ua == 0L) {
                ua = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
            }
            if (ua != Long.MIN_VALUE) {
                currentMa = Math.abs(ua) / 1000.0;
            }
        }

        int thermal = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                thermal = pm.getCurrentThermalStatus();
            }
        }

        return new IsolationStatus(
                model,
                os,
                abi,
                airplaneMode,
                charging,
                levelPct,
                tempC,
                voltageMv,
                currentMa,
                brightness,
                thermal,
                thermalStatusName(thermal)
        );
    }

    public static int normalizeVoltageMv(int rawVoltage) {
        if (rawVoltage <= 0) {
            return 3850; // Nominal Li-ion fallback if sensor returns 0
        }
        // Some legacy HALs report volts (<100) or microvolts (>100_000) instead of millivolts.
        if (rawVoltage < 100) {
            return rawVoltage * 1000;
        }
        if (rawVoltage > 100_000) {
            return rawVoltage / 1000;
        }
        return rawVoltage;
    }

    public static String thermalStatusName(int status) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return "N/A";
        }
        switch (status) {
            case PowerManager.THERMAL_STATUS_NONE:
                return "NONE";
            case PowerManager.THERMAL_STATUS_LIGHT:
                return "LIGHT";
            case PowerManager.THERMAL_STATUS_MODERATE:
                return "MODERATE";
            case PowerManager.THERMAL_STATUS_SEVERE:
                return "SEVERE";
            case PowerManager.THERMAL_STATUS_CRITICAL:
                return "CRITICAL";
            case PowerManager.THERMAL_STATUS_EMERGENCY:
                return "EMERGENCY";
            case PowerManager.THERMAL_STATUS_SHUTDOWN:
                return "SHUTDOWN";
            default:
                return "UNKNOWN(" + status + ")";
        }
    }
}
