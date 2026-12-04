package com.omaralmukhtar.cbebenchmark.metrics;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;

import com.omaralmukhtar.cbebenchmark.data.DatasetFile;
import com.omaralmukhtar.cbebenchmark.pipeline.BenchmarkPipeline;
import com.omaralmukhtar.cbebenchmark.pipeline.CompressionAlgorithm;
import com.omaralmukhtar.cbebenchmark.pipeline.EncryptionAlgorithm;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Collects hardware battery telemetry (BatteryManager), kernel microprocessor CPU time,
 * thermal state, and computes PowerTutor linear CPU energy estimates in millijoules.
 */
public final class MetricsCollector {

    // PowerTutor-style linear CPU power model parameters (mW) tuned for modern 64-bit ARM mid-range SoCs (e.g. Exynos 1580).
    // P_cpu(mW) = (betaMin + betaSpan * freqScale) * u + betaBase
    private static final double POWERTUTOR_BETA_MIN_MW = 180.0;
    private static final double POWERTUTOR_BETA_MAX_MW = 950.0;
    private static final double POWERTUTOR_BETA_DEFAULT_MW = 650.0;
    private static final double POWERTUTOR_BETA_BASE_MW = 50.0;
    private static final long NOMINAL_MIN_FREQ_KHZ = 400_000L;
    private static final long NOMINAL_MAX_FREQ_KHZ = 2_900_000L;

    private final Context appContext;
    private final BatteryManager batteryManager;
    private final PowerManager powerManager;

    public MetricsCollector(Context context) {
        this.appContext = context.getApplicationContext();
        this.batteryManager = (BatteryManager) appContext.getSystemService(Context.BATTERY_SERVICE);
        this.powerManager = (PowerManager) appContext.getSystemService(Context.POWER_SERVICE);
    }

    public static final class BatterySnapshot {
        public final int voltageMv;
        public final double currentMa;
        public final long energyCounterNwh;
        public final double tempC;
        public final int levelPct;
        public final int thermalStatus;
        public final boolean isCharging;

        public BatterySnapshot(
                int voltageMv,
                double currentMa,
                long energyCounterNwh,
                double tempC,
                int levelPct,
                int thermalStatus,
                boolean isCharging
        ) {
            this.voltageMv = voltageMv;
            this.currentMa = currentMa;
            this.energyCounterNwh = energyCounterNwh;
            this.tempC = tempC;
            this.levelPct = levelPct;
            this.thermalStatus = thermalStatus;
            this.isCharging = isCharging;
        }
    }

    /**
     * Periodically samples BATTERY_PROPERTY_CURRENT_NOW during an active iteration so
     * multi-second 10 MB / 50 MB runs capture averaged real hardware current draw.
     */
    public final class ActiveCurrentSampler {
        private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
        private final AtomicLong sumMicroAmps = new AtomicLong(0L);
        private final AtomicInteger sampleCount = new AtomicInteger(0);
        private ScheduledFuture<?> task;

        public void start() {
            sampleOnce();
            task = executor.scheduleAtFixedRate(this::sampleOnce, 80L, 80L, TimeUnit.MILLISECONDS);
        }

        private void sampleOnce() {
            if (batteryManager == null) {
                return;
            }
            long ua = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (ua == Long.MIN_VALUE || ua == 0L) {
                ua = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
            }
            if (ua != Long.MIN_VALUE && ua != 0L) {
                sumMicroAmps.addAndGet(Math.abs(ua));
                sampleCount.incrementAndGet();
            }
        }

        public SampleSummary stopAndSummarize() {
            if (task != null) {
                task.cancel(false);
            }
            sampleOnce();
            executor.shutdownNow();
            int count = sampleCount.get();
            double avgMa = count > 0 ? (sumMicroAmps.get() / (double) count) / 1000.0 : 0.0;
            return new SampleSummary(avgMa, count);
        }
    }

    public static final class SampleSummary {
        public final double avgCurrentMa;
        public final int sampleCount;

        public SampleSummary(double avgCurrentMa, int sampleCount) {
            this.avgCurrentMa = avgCurrentMa;
            this.sampleCount = sampleCount;
        }
    }

    public ActiveCurrentSampler startCurrentSampling() {
        ActiveCurrentSampler sampler = new ActiveCurrentSampler();
        sampler.start();
        return sampler;
    }

    public BatterySnapshot captureSnapshot() {
        Intent batteryIntent = appContext.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int status = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1) : -1;
        int plugged = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) : 0;
        boolean isCharging = plugged != 0
                || status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;

        int rawVoltage = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) : 0;
        int voltageMv = EnvironmentMonitor.normalizeVoltageMv(rawVoltage);

        int rawTemp = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) : 0;
        double tempC = rawTemp / 10.0;

        int level = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
        int scale = batteryIntent != null ? batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
        int levelPct = (level >= 0 && scale > 0) ? (int) ((level * 100f) / scale) : -1;

        double currentMa = 0.0;
        long energyCounterNwh = Long.MIN_VALUE;
        if (batteryManager != null) {
            long ua = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (ua == Long.MIN_VALUE || ua == 0L) {
                ua = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
            }
            if (ua != Long.MIN_VALUE) {
                currentMa = Math.abs(ua) / 1000.0;
            }
            energyCounterNwh = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER);
        }

        int thermalStatus = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            thermalStatus = powerManager.getCurrentThermalStatus();
        }

        return new BatterySnapshot(voltageMv, currentMa, energyCounterNwh, tempC, levelPct, thermalStatus, isCharging);
    }

    public BenchmarkRecord buildRecord(
            String runId,
            int iteration,
            DatasetFile datasetFile,
            CompressionAlgorithm compression,
            EncryptionAlgorithm encryption,
            BenchmarkPipeline.StageExecutionResult exec,
            BatterySnapshot startSnap,
            BatterySnapshot endSnap,
            SampleSummary currentSummary
    ) {
        long origBytes = exec.originalSizeBytes;
        long compBytes = exec.compressedSizeBytes;

        double compressionRatio = origBytes > 0 ? (compBytes / (double) origBytes) : 1.0;
        double spaceSavingsPct = (1.0 - compressionRatio) * 100.0;

        double totalWallMs = exec.getTotalWallMs();
        double totalCpuMs = exec.getTotalCpuMs();

        double originalMb = origBytes / 1_048_576.0;
        double wallSec = totalWallMs / 1000.0;
        double throughputMbPerSec = wallSec > 0.0 ? (originalMb / wallSec) : 0.0;

        double compCpuUtilPct = computeCpuUtilPct(exec.compressionCpuMs, exec.compressionWallMs);
        double encCpuUtilPct = computeCpuUtilPct(exec.encryptionCpuMs, exec.encryptionWallMs);
        double totalCpuUtilPct = computeCpuUtilPct(totalCpuMs, totalWallMs);

        long cpuFreqKhz = readHighestOnlineCpuFreqKhz();

        int avgVoltageMv = (startSnap.voltageMv + endSnap.voltageMv) / 2;
        double avgCurrentMa = currentSummary.sampleCount > 0 && currentSummary.avgCurrentMa > 0.0
                ? currentSummary.avgCurrentMa
                : (startSnap.currentMa + endSnap.currentMa) / 2.0;

        // Hardware BatteryManager electrical power & energy
        double batteryPowerMw = avgCurrentMa * (avgVoltageMv / 1000.0);
        double batteryEnergyMj = batteryPowerMw * wallSec;

        long energyCounterDeltaNwh = 0L;
        if (startSnap.energyCounterNwh != Long.MIN_VALUE
                && endSnap.energyCounterNwh != Long.MIN_VALUE
                && startSnap.energyCounterNwh >= endSnap.energyCounterNwh) {
            energyCounterDeltaNwh = startSnap.energyCounterNwh - endSnap.energyCounterNwh;
        }

        // PowerTutor mathematical CPU energy model:
        // P_cpu (mW) = beta_cpu(f) * u + beta_base, where u = clamp(cpuTime / wallTime, 0, 1)
        double cpuActiveFraction = totalWallMs > 0.0
                ? Math.min(1.0, Math.max(0.0, totalCpuMs / totalWallMs))
                : 0.0;
        double betaCpuMw = computeBetaCpuMw(cpuFreqKhz);
        double powerTutorPowerMw = (betaCpuMw * cpuActiveFraction) + POWERTUTOR_BETA_BASE_MW;
        double powerTutorEnergyMj = powerTutorPowerMw * wallSec;

        double energyPerMbMj = originalMb > 0.0 ? (powerTutorEnergyMj / originalMb) : 0.0;
        double batteryEnergyPerMbMj = originalMb > 0.0 ? (batteryEnergyMj / originalMb) : 0.0;
        double bytesPerMilliJoule = powerTutorEnergyMj > 0.0 ? (origBytes / powerTutorEnergyMj) : 0.0;

        return new BenchmarkRecord(
                Instant.now().toString(),
                runId,
                iteration,
                datasetFile.getType().getId(),
                datasetFile.getSize().getId(),
                origBytes,
                compBytes,
                exec.encryptedSizeBytes,
                compressionRatio,
                spaceSavingsPct,
                compression.getId(),
                encryption.getId(),
                exec.cryptoProvider,
                exec.compressionWallMs,
                exec.compressionCpuMs,
                exec.encryptionWallMs,
                exec.encryptionCpuMs,
                totalWallMs,
                totalCpuMs,
                throughputMbPerSec,
                compCpuUtilPct,
                encCpuUtilPct,
                totalCpuUtilPct,
                cpuFreqKhz,
                avgVoltageMv,
                avgCurrentMa,
                currentSummary.sampleCount,
                batteryPowerMw,
                batteryEnergyMj,
                energyCounterDeltaNwh,
                powerTutorPowerMw,
                powerTutorEnergyMj,
                energyPerMbMj,
                batteryEnergyPerMbMj,
                bytesPerMilliJoule,
                endSnap.tempC,
                endSnap.thermalStatus,
                endSnap.levelPct,
                startSnap.isCharging || endSnap.isCharging
        );
    }

    public static double computeCpuUtilPct(double cpuTimeMs, double wallTimeMs) {
        if (wallTimeMs <= 0.0) {
            return 0.0;
        }
        return Math.min(100.0, Math.max(0.0, (cpuTimeMs / wallTimeMs) * 100.0));
    }

    private static double computeBetaCpuMw(long cpuFreqKhz) {
        if (cpuFreqKhz <= 0L) {
            return POWERTUTOR_BETA_DEFAULT_MW;
        }
        double clamped = Math.max(NOMINAL_MIN_FREQ_KHZ, Math.min(NOMINAL_MAX_FREQ_KHZ, cpuFreqKhz));
        double freqRatio = (clamped - NOMINAL_MIN_FREQ_KHZ) / (double) (NOMINAL_MAX_FREQ_KHZ - NOMINAL_MIN_FREQ_KHZ);
        return POWERTUTOR_BETA_MIN_MW + freqRatio * (POWERTUTOR_BETA_MAX_MW - POWERTUTOR_BETA_MIN_MW);
    }

    /**
     * Best-effort read of highest scaling_cur_freq across CPU cores.
     * Returns -1 if blocked by SELinux on Android 15.
     */
    private static long readHighestOnlineCpuFreqKhz() {
        long maxKhz = -1L;
        int cores = Runtime.getRuntime().availableProcessors();
        for (int cpu = 0; cpu < Math.min(cores, 12); cpu++) {
            File f = new File("/sys/devices/system/cpu/cpu" + cpu + "/cpufreq/scaling_cur_freq");
            if (!f.canRead()) {
                continue;
            }
            try (BufferedReader reader = new BufferedReader(new FileReader(f))) {
                String line = reader.readLine();
                if (line != null) {
                    long khz = Long.parseLong(line.trim());
                    if (khz > maxKhz) {
                        maxKhz = khz;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return maxKhz;
    }
}
