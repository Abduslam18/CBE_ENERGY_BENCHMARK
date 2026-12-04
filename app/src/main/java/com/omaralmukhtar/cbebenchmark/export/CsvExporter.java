package com.omaralmukhtar.cbebenchmark.export;

import android.content.Context;

import com.omaralmukhtar.cbebenchmark.metrics.BenchmarkRecord;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Persists raw per-iteration empirical benchmark records incrementally to CSV
 * and writes aggregated per-configuration summary statistics for statistical analysis.
 */
public final class CsvExporter {

    private static final String RAW_HEADER = String.join(",",
            "timestamp_iso",
            "run_id",
            "iteration",
            "dataset_type",
            "dataset_size",
            "original_bytes",
            "compressed_bytes",
            "encrypted_bytes",
            "compression_ratio",
            "space_savings_pct",
            "compression_algo",
            "encryption_algo",
            "crypto_provider",
            "compression_wall_ms",
            "compression_cpu_ms",
            "encryption_wall_ms",
            "encryption_cpu_ms",
            "total_wall_ms",
            "total_cpu_ms",
            "throughput_mb_s",
            "compression_cpu_util_pct",
            "encryption_cpu_util_pct",
            "total_cpu_util_pct",
            "cpu_freq_khz",
            "battery_voltage_mv",
            "battery_current_ma",
            "current_sample_count",
            "battery_power_mw",
            "battery_energy_mj",
            "energy_counter_delta_nwh",
            "powertutor_power_mw",
            "powertutor_energy_mj",
            "powertutor_energy_per_mb_mj",
            "battery_energy_per_mb_mj",
            "bytes_per_mj",
            "battery_temp_c",
            "thermal_status",
            "battery_level_pct",
            "is_charging"
    );

    private static final String SUMMARY_HEADER = String.join(",",
            "run_id",
            "dataset_type",
            "dataset_size",
            "compression_algo",
            "encryption_algo",
            "n_iterations",
            "mean_compression_ratio",
            "mean_space_savings_pct",
            "mean_comp_wall_ms",
            "mean_enc_wall_ms",
            "mean_total_wall_ms",
            "std_total_wall_ms",
            "mean_total_cpu_ms",
            "mean_throughput_mb_s",
            "mean_cpu_util_pct",
            "mean_powertutor_energy_mj",
            "std_powertutor_energy_mj",
            "mean_battery_energy_mj",
            "mean_battery_current_ma",
            "mean_battery_temp_c"
    );

    private CsvExporter() {
    }

    public static File getResultsDir(Context context) {
        File dir = context.getExternalFilesDir("results");
        if (dir == null) {
            dir = new File(context.getFilesDir(), "results");
        }
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    /**
     * Streaming writer that appends and flushes each iteration immediately to prevent data loss.
     */
    public static final class IncrementalRawCsvWriter implements AutoCloseable {
        private final File file;
        private final BufferedWriter writer;

        public IncrementalRawCsvWriter(File resultsDir, String runId) throws IOException {
            if (!resultsDir.exists() && !resultsDir.mkdirs()) {
                throw new IOException("Cannot create results dir: " + resultsDir.getAbsolutePath());
            }
            this.file = new File(resultsDir, "benchmark_raw_" + runId + ".csv");
            this.writer = new BufferedWriter(new FileWriter(this.file, false));
            this.writer.write(RAW_HEADER);
            this.writer.newLine();
            this.writer.flush();
        }

        public void writeRecord(BenchmarkRecord r) throws IOException {
            String row = String.format(Locale.US,
                    "%s,%s,%d,%s,%s,%d,%d,%d,%.6f,%.3f,%s,%s,%s,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.2f,%.2f,%.2f,%d,%d,%.3f,%d,%.3f,%.4f,%d,%.3f,%.4f,%.4f,%.4f,%.2f,%.1f,%d,%d,%b",
                    csvSafe(r.timestampIso),
                    csvSafe(r.runId),
                    r.iteration,
                    csvSafe(r.datasetType),
                    csvSafe(r.datasetSizeLabel),
                    r.originalSizeBytes,
                    r.compressedSizeBytes,
                    r.encryptedSizeBytes,
                    r.compressionRatio,
                    r.spaceSavingsPct,
                    csvSafe(r.compressionAlgorithm),
                    csvSafe(r.encryptionAlgorithm),
                    csvSafe(r.cryptoProvider),
                    r.compressionWallMs,
                    r.compressionCpuMs,
                    r.encryptionWallMs,
                    r.encryptionCpuMs,
                    r.totalWallMs,
                    r.totalCpuMs,
                    r.throughputMbPerSec,
                    r.compressionCpuUtilPct,
                    r.encryptionCpuUtilPct,
                    r.totalCpuUtilPct,
                    r.cpuFreqKhz,
                    r.batteryVoltageMv,
                    r.batteryCurrentMa,
                    r.currentSampleCount,
                    r.batteryPowerMw,
                    r.batteryEnergyMj,
                    r.energyCounterDeltaNwh,
                    r.powerTutorPowerMw,
                    r.powerTutorEnergyMj,
                    r.energyPerMbMj,
                    r.batteryEnergyPerMbMj,
                    r.bytesPerMilliJoule,
                    r.batteryTempC,
                    r.thermalStatus,
                    r.batteryLevelPct,
                    r.isCharging
            );
            writer.write(row);
            writer.newLine();
            writer.flush();
        }

        public File getFile() {
            return file;
        }

        @Override
        public void close() throws IOException {
            writer.flush();
            writer.close();
        }
    }

    public static File writeSummaryCsv(File resultsDir, String runId, List<BenchmarkRecord> records) throws IOException {
        if (!resultsDir.exists() && !resultsDir.mkdirs()) {
            throw new IOException("Cannot create results dir: " + resultsDir.getAbsolutePath());
        }
        File summaryFile = new File(resultsDir, "benchmark_summary_" + runId + ".csv");

        Map<String, List<BenchmarkRecord>> grouped = new LinkedHashMap<>();
        for (BenchmarkRecord r : records) {
            String key = r.datasetType + "|" + r.datasetSizeLabel + "|" + r.compressionAlgorithm + "|" + r.encryptionAlgorithm;
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
        }

        try (BufferedWriter writer = new BufferedWriter(new FileWriter(summaryFile, false))) {
            writer.write(SUMMARY_HEADER);
            writer.newLine();

            for (List<BenchmarkRecord> group : grouped.values()) {
                if (group.isEmpty()) {
                    continue;
                }
                BenchmarkRecord first = group.get(0);
                int n = group.size();

                double sumRatio = 0, sumSavings = 0, sumCompWall = 0, sumEncWall = 0;
                double sumTotalWall = 0, sumTotalCpu = 0, sumThroughput = 0, sumCpuUtil = 0;
                double sumPtEnergy = 0, sumBattEnergy = 0, sumCurrMa = 0, sumTempC = 0;

                for (BenchmarkRecord r : group) {
                    sumRatio += r.compressionRatio;
                    sumSavings += r.spaceSavingsPct;
                    sumCompWall += r.compressionWallMs;
                    sumEncWall += r.encryptionWallMs;
                    sumTotalWall += r.totalWallMs;
                    sumTotalCpu += r.totalCpuMs;
                    sumThroughput += r.throughputMbPerSec;
                    sumCpuUtil += r.totalCpuUtilPct;
                    sumPtEnergy += r.powerTutorEnergyMj;
                    sumBattEnergy += r.batteryEnergyMj;
                    sumCurrMa += r.batteryCurrentMa;
                    sumTempC += r.batteryTempC;
                }

                double meanWall = sumTotalWall / n;
                double meanPt = sumPtEnergy / n;
                double varWall = 0;
                double varPt = 0;
                if (n > 1) {
                    for (BenchmarkRecord r : group) {
                        double dw = r.totalWallMs - meanWall;
                        double dp = r.powerTutorEnergyMj - meanPt;
                        varWall += dw * dw;
                        varPt += dp * dp;
                    }
                    varWall /= (n - 1);
                    varPt /= (n - 1);
                }

                String row = String.format(Locale.US,
                        "%s,%s,%s,%s,%s,%d,%.6f,%.3f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.2f,%.4f,%.4f,%.4f,%.3f,%.2f",
                        csvSafe(runId),
                        csvSafe(first.datasetType),
                        csvSafe(first.datasetSizeLabel),
                        csvSafe(first.compressionAlgorithm),
                        csvSafe(first.encryptionAlgorithm),
                        n,
                        sumRatio / n,
                        sumSavings / n,
                        sumCompWall / n,
                        sumEncWall / n,
                        meanWall,
                        Math.sqrt(varWall),
                        sumTotalCpu / n,
                        sumThroughput / n,
                        sumCpuUtil / n,
                        meanPt,
                        Math.sqrt(varPt),
                        sumBattEnergy / n,
                        sumCurrMa / n,
                        sumTempC / n
                );
                writer.write(row);
                writer.newLine();
            }
            writer.flush();
        }
        return summaryFile;
    }

    private static String csvSafe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace(",", "_").replace("\n", " ").replace("\r", " ");
    }
}
