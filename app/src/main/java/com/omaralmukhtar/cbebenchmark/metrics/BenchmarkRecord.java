package com.omaralmukhtar.cbebenchmark.metrics;

/**
 * Immutable empirical measurement record for one benchmark iteration.
 */
public final class BenchmarkRecord {
    public final String timestampIso;
    public final String runId;
    public final int iteration;
    public final String datasetType;
    public final String datasetSizeLabel;
    public final long originalSizeBytes;
    public final long compressedSizeBytes;
    public final long encryptedSizeBytes;
    public final double compressionRatio;
    public final double spaceSavingsPct;
    public final String compressionAlgorithm;
    public final String encryptionAlgorithm;
    public final String cryptoProvider;

    public final double compressionWallMs;
    public final double compressionCpuMs;
    public final double encryptionWallMs;
    public final double encryptionCpuMs;
    public final double totalWallMs;
    public final double totalCpuMs;
    public final double throughputMbPerSec;

    public final double compressionCpuUtilPct;
    public final double encryptionCpuUtilPct;
    public final double totalCpuUtilPct;
    public final long cpuFreqKhz;

    public final int batteryVoltageMv;
    public final double batteryCurrentMa;
    public final int currentSampleCount;
    public final double batteryPowerMw;
    public final double batteryEnergyMj;
    public final long energyCounterDeltaNwh;

    public final double powerTutorPowerMw;
    public final double powerTutorEnergyMj;
    public final double energyPerMbMj;
    public final double batteryEnergyPerMbMj;
    public final double bytesPerMilliJoule;

    public final double batteryTempC;
    public final int thermalStatus;
    public final int batteryLevelPct;
    public final boolean isCharging;

    public BenchmarkRecord(
            String timestampIso,
            String runId,
            int iteration,
            String datasetType,
            String datasetSizeLabel,
            long originalSizeBytes,
            long compressedSizeBytes,
            long encryptedSizeBytes,
            double compressionRatio,
            double spaceSavingsPct,
            String compressionAlgorithm,
            String encryptionAlgorithm,
            String cryptoProvider,
            double compressionWallMs,
            double compressionCpuMs,
            double encryptionWallMs,
            double encryptionCpuMs,
            double totalWallMs,
            double totalCpuMs,
            double throughputMbPerSec,
            double compressionCpuUtilPct,
            double encryptionCpuUtilPct,
            double totalCpuUtilPct,
            long cpuFreqKhz,
            int batteryVoltageMv,
            double batteryCurrentMa,
            int currentSampleCount,
            double batteryPowerMw,
            double batteryEnergyMj,
            long energyCounterDeltaNwh,
            double powerTutorPowerMw,
            double powerTutorEnergyMj,
            double energyPerMbMj,
            double batteryEnergyPerMbMj,
            double bytesPerMilliJoule,
            double batteryTempC,
            int thermalStatus,
            int batteryLevelPct,
            boolean isCharging
    ) {
        this.timestampIso = timestampIso;
        this.runId = runId;
        this.iteration = iteration;
        this.datasetType = datasetType;
        this.datasetSizeLabel = datasetSizeLabel;
        this.originalSizeBytes = originalSizeBytes;
        this.compressedSizeBytes = compressedSizeBytes;
        this.encryptedSizeBytes = encryptedSizeBytes;
        this.compressionRatio = compressionRatio;
        this.spaceSavingsPct = spaceSavingsPct;
        this.compressionAlgorithm = compressionAlgorithm;
        this.encryptionAlgorithm = encryptionAlgorithm;
        this.cryptoProvider = cryptoProvider;
        this.compressionWallMs = compressionWallMs;
        this.compressionCpuMs = compressionCpuMs;
        this.encryptionWallMs = encryptionWallMs;
        this.encryptionCpuMs = encryptionCpuMs;
        this.totalWallMs = totalWallMs;
        this.totalCpuMs = totalCpuMs;
        this.throughputMbPerSec = throughputMbPerSec;
        this.compressionCpuUtilPct = compressionCpuUtilPct;
        this.encryptionCpuUtilPct = encryptionCpuUtilPct;
        this.totalCpuUtilPct = totalCpuUtilPct;
        this.cpuFreqKhz = cpuFreqKhz;
        this.batteryVoltageMv = batteryVoltageMv;
        this.batteryCurrentMa = batteryCurrentMa;
        this.currentSampleCount = currentSampleCount;
        this.batteryPowerMw = batteryPowerMw;
        this.batteryEnergyMj = batteryEnergyMj;
        this.energyCounterDeltaNwh = energyCounterDeltaNwh;
        this.powerTutorPowerMw = powerTutorPowerMw;
        this.powerTutorEnergyMj = powerTutorEnergyMj;
        this.energyPerMbMj = energyPerMbMj;
        this.batteryEnergyPerMbMj = batteryEnergyPerMbMj;
        this.bytesPerMilliJoule = bytesPerMilliJoule;
        this.batteryTempC = batteryTempC;
        this.thermalStatus = thermalStatus;
        this.batteryLevelPct = batteryLevelPct;
        this.isCharging = isCharging;
    }
}
