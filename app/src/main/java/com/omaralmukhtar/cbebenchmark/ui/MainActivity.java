package com.omaralmukhtar.cbebenchmark.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.omaralmukhtar.cbebenchmark.R;
import com.omaralmukhtar.cbebenchmark.data.DatasetGenerator;
import com.omaralmukhtar.cbebenchmark.data.DatasetSize;
import com.omaralmukhtar.cbebenchmark.data.DatasetType;
import com.omaralmukhtar.cbebenchmark.export.CsvExporter;
import com.omaralmukhtar.cbebenchmark.metrics.BenchmarkRecord;
import com.omaralmukhtar.cbebenchmark.metrics.EnvironmentMonitor;
import com.omaralmukhtar.cbebenchmark.pipeline.CompressionAlgorithm;
import com.omaralmukhtar.cbebenchmark.pipeline.EncryptionAlgorithm;
import com.omaralmukhtar.cbebenchmark.service.BenchmarkConfig;
import com.omaralmukhtar.cbebenchmark.service.BenchmarkForegroundService;
import com.omaralmukhtar.cbebenchmark.service.BenchmarkSessionManager;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lightweight Material 3 control surface for dataset generation, experimental isolation checks,
 * CBE matrix configuration, foreground benchmark control, and CSV export.
 */
public class MainActivity extends AppCompatActivity {

    private TextView tvDeviceInfo;
    private TextView tvIsolationStatus;
    private TextView tvDatasetStatus;
    private TextView tvDatasetPath;
    private LinearProgressIndicator progressDataset;
    private MaterialButton btnGenerateDataset;
    private MaterialButton btnVerifyDataset;

    private ChipGroup chipGroupTypes;
    private ChipGroup chipGroupSizes;
    private ChipGroup chipGroupCompressions;
    private ChipGroup chipGroupEncryptions;
    private ChipGroup chipGroupIterations;
    private ChipGroup chipGroupWarmup;
    private ChipGroup chipGroupCooldown;
    private TextView tvMatrixSummary;

    private MaterialButton btnStartBenchmark;
    private MaterialButton btnStopBenchmark;
    private LinearProgressIndicator progressBenchmark;
    private TextView tvBenchmarkStage;
    private TextView tvBenchmarkStatus;
    private TextView tvLiveMetrics;

    private TextView tvCsvPaths;
    private MaterialButton btnShareRawCsv;
    private MaterialButton btnShareSummaryCsv;
    private TextView tvRecentLog;

    private final Map<DatasetType, Chip> typeChips = new LinkedHashMap<>();
    private final Map<DatasetSize, Chip> sizeChips = new LinkedHashMap<>();
    private final Map<CompressionAlgorithm, Chip> compChips = new LinkedHashMap<>();
    private final Map<EncryptionAlgorithm, Chip> encChips = new LinkedHashMap<>();

    private final int[] iterationOptions = {1, 5, 10, 30, 50};
    private final int[] warmupOptions = {0, 1, 2};
    private final long[] cooldownOptions = {0L, 1000L, 2000L, 2500L, 3000L};

    private final ExecutorService datasetExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean datasetCancelFlag = new AtomicBoolean(false);
    private volatile boolean isGeneratingDataset = false;

    private File lastRawCsv;
    private File lastSummaryCsv;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> launchBenchmarkService());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        populateChipGroups();
        applyPresetSmoke();
        wireActions();
        refreshEnvironmentStatus();
        verifyDatasets();
        observeSessionState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshEnvironmentStatus();
    }

    @Override
    protected void onDestroy() {
        datasetCancelFlag.set(true);
        datasetExecutor.shutdownNow();
        super.onDestroy();
    }

    private void bindViews() {
        tvDeviceInfo = findViewById(R.id.tvDeviceInfo);
        tvIsolationStatus = findViewById(R.id.tvIsolationStatus);
        tvDatasetStatus = findViewById(R.id.tvDatasetStatus);
        tvDatasetPath = findViewById(R.id.tvDatasetPath);
        progressDataset = findViewById(R.id.progressDataset);
        btnGenerateDataset = findViewById(R.id.btnGenerateDataset);
        btnVerifyDataset = findViewById(R.id.btnVerifyDataset);

        chipGroupTypes = findViewById(R.id.chipGroupTypes);
        chipGroupSizes = findViewById(R.id.chipGroupSizes);
        chipGroupCompressions = findViewById(R.id.chipGroupCompressions);
        chipGroupEncryptions = findViewById(R.id.chipGroupEncryptions);
        chipGroupIterations = findViewById(R.id.chipGroupIterations);
        chipGroupWarmup = findViewById(R.id.chipGroupWarmup);
        chipGroupCooldown = findViewById(R.id.chipGroupCooldown);
        tvMatrixSummary = findViewById(R.id.tvMatrixSummary);

        btnStartBenchmark = findViewById(R.id.btnStartBenchmark);
        btnStopBenchmark = findViewById(R.id.btnStopBenchmark);
        progressBenchmark = findViewById(R.id.progressBenchmark);
        tvBenchmarkStage = findViewById(R.id.tvBenchmarkStage);
        tvBenchmarkStatus = findViewById(R.id.tvBenchmarkStatus);
        tvLiveMetrics = findViewById(R.id.tvLiveMetrics);

        tvCsvPaths = findViewById(R.id.tvCsvPaths);
        btnShareRawCsv = findViewById(R.id.btnShareRawCsv);
        btnShareSummaryCsv = findViewById(R.id.btnShareSummaryCsv);
        tvRecentLog = findViewById(R.id.tvRecentLog);

        File datasetsDir = DatasetGenerator.getDatasetsDir(this);
        tvDatasetPath.setText("Dir: " + datasetsDir.getAbsolutePath() + "\n(Optional: place multimedia_<size>.mp4 here)");

        File resultsDir = CsvExporter.getResultsDir(this);
        tvCsvPaths.setText("Results dir: " + resultsDir.getAbsolutePath());
    }

    private void populateChipGroups() {
        for (DatasetType t : DatasetType.values()) {
            Chip chip = createFilterChip(t.getDisplayName());
            typeChips.put(t, chip);
            chipGroupTypes.addView(chip);
        }

        for (DatasetSize s : DatasetSize.values()) {
            Chip chip = createFilterChip(s.getDisplayName());
            sizeChips.put(s, chip);
            chipGroupSizes.addView(chip);
        }

        for (CompressionAlgorithm c : CompressionAlgorithm.values()) {
            Chip chip = createFilterChip(c.getId());
            compChips.put(c, chip);
            chipGroupCompressions.addView(chip);
        }

        for (EncryptionAlgorithm e : EncryptionAlgorithm.values()) {
            Chip chip = createFilterChip(e.getId());
            encChips.put(e, chip);
            chipGroupEncryptions.addView(chip);
        }

        for (int i = 0; i < iterationOptions.length; i++) {
            Chip chip = createChoiceChip(String.valueOf(iterationOptions[i]), i);
            chipGroupIterations.addView(chip);
            if (iterationOptions[i] == 10) {
                chip.setChecked(true);
            }
        }
        chipGroupIterations.setOnCheckedStateChangeListener((group, checkedIds) -> updateMatrixSummary());

        for (int i = 0; i < warmupOptions.length; i++) {
            Chip chip = createChoiceChip(String.valueOf(warmupOptions[i]), i);
            chipGroupWarmup.addView(chip);
            if (warmupOptions[i] == 1) {
                chip.setChecked(true);
            }
        }
        chipGroupWarmup.setOnCheckedStateChangeListener((group, checkedIds) -> updateMatrixSummary());

        for (int i = 0; i < cooldownOptions.length; i++) {
            String label = cooldownOptions[i] == 0 ? "0 ms" : (cooldownOptions[i] / 1000.0) + " s";
            Chip chip = createChoiceChip(label, i);
            chipGroupCooldown.addView(chip);
            if (cooldownOptions[i] == 2500L) {
                chip.setChecked(true);
            }
        }
        chipGroupCooldown.setOnCheckedStateChangeListener((group, checkedIds) -> updateMatrixSummary());
    }

    private Chip createFilterChip(String label) {
        Chip chip = new Chip(this);
        chip.setText(label);
        chip.setCheckable(true);
        chip.setCheckedIconVisible(true);
        chip.setOnCheckedChangeListener((buttonView, isChecked) -> updateMatrixSummary());
        return chip;
    }

    private Chip createChoiceChip(String label, int tagIndex) {
        Chip chip = new Chip(this);
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setTag(tagIndex);
        chip.setCheckable(true);
        chip.setCheckedIconVisible(false);
        return chip;
    }

    private void wireActions() {
        findViewById(R.id.btnRefreshEnv).setOnClickListener(v -> refreshEnvironmentStatus());
        btnGenerateDataset.setOnClickListener(v -> startDatasetGeneration());
        btnVerifyDataset.setOnClickListener(v -> verifyDatasets());

        findViewById(R.id.btnPresetSmoke).setOnClickListener(v -> applyPresetSmoke());
        findViewById(R.id.btnPresetRq3).setOnClickListener(v -> applyPresetRq3());
        findViewById(R.id.btnPresetFull).setOnClickListener(v -> applyPresetFull());

        btnStartBenchmark.setOnClickListener(v -> onStartBenchmarkClicked());
        btnStopBenchmark.setOnClickListener(v -> {
            BenchmarkSessionManager.getInstance().requestCancel();
            Intent stopIntent = new Intent(this, BenchmarkForegroundService.class);
            stopIntent.setAction(BenchmarkForegroundService.ACTION_STOP);
            startService(stopIntent);
        });

        btnShareRawCsv.setOnClickListener(v -> shareCsvFile(lastRawCsv, "Share Raw Benchmark CSV"));
        btnShareSummaryCsv.setOnClickListener(v -> shareCsvFile(lastSummaryCsv, "Share Summary Benchmark CSV"));
    }

    private void applyPresetSmoke() {
        setAllChecked(typeChips, false);
        setAllChecked(sizeChips, false);
        setAllChecked(compChips, false);
        setAllChecked(encChips, false);

        typeChips.get(DatasetType.TEXT).setChecked(true);
        sizeChips.get(DatasetSize.SIZE_100KB).setChecked(true);
        compChips.get(CompressionAlgorithm.NONE).setChecked(true);
        compChips.get(CompressionAlgorithm.GZIP).setChecked(true);
        encChips.get(EncryptionAlgorithm.AES_128_GCM).setChecked(true);
        encChips.get(EncryptionAlgorithm.BLOWFISH_128_CBC).setChecked(true);

        selectChipByTag(chipGroupIterations, 0); // 1 iter
        selectChipByTag(chipGroupWarmup, 1);     // 1 warmup
        selectChipByTag(chipGroupCooldown, 0);   // 0 ms
        updateMatrixSummary();
    }

    private void applyPresetRq3() {
        setAllChecked(typeChips, false);
        setAllChecked(sizeChips, false);
        setAllChecked(compChips, false);
        setAllChecked(encChips, true);

        typeChips.get(DatasetType.TEXT).setChecked(true);
        typeChips.get(DatasetType.JSON).setChecked(true);
        sizeChips.get(DatasetSize.SIZE_1MB).setChecked(true);
        sizeChips.get(DatasetSize.SIZE_10MB).setChecked(true);
        compChips.get(CompressionAlgorithm.NONE).setChecked(true);
        compChips.get(CompressionAlgorithm.DEFLATE).setChecked(true);

        selectChipByTag(chipGroupIterations, 2); // 10 iters
        selectChipByTag(chipGroupWarmup, 1);     // 1 warmup
        selectChipByTag(chipGroupCooldown, 3);   // 2.5 s
        updateMatrixSummary();
    }

    private void applyPresetFull() {
        setAllChecked(typeChips, true);
        setAllChecked(sizeChips, true);
        setAllChecked(compChips, true);
        setAllChecked(encChips, true);

        selectChipByTag(chipGroupIterations, 4); // 50 iters
        selectChipByTag(chipGroupWarmup, 1);     // 1 warmup
        selectChipByTag(chipGroupCooldown, 3);   // 2.5 s
        updateMatrixSummary();
    }

    private <T> void setAllChecked(Map<T, Chip> map, boolean checked) {
        for (Chip c : map.values()) {
            c.setChecked(checked);
        }
    }

    private void selectChipByTag(ChipGroup group, int tagIndex) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof Chip && Integer.valueOf(tagIndex).equals(child.getTag())) {
                ((Chip) child).setChecked(true);
                return;
            }
        }
    }

    private void refreshEnvironmentStatus() {
        EnvironmentMonitor.IsolationStatus s = EnvironmentMonitor.inspect(this);
        tvDeviceInfo.setText(String.format(Locale.US, "%s | %s | ABI: %s",
                s.deviceModel, s.androidVersion, s.primaryAbi));

        String airplaneLabel = s.airplaneModeOn ? "ON (OK)" : "OFF (Enable Airplane Mode!)";
        String powerLabel = s.isCharging ? "CHARGING (Unplug USB for battery drain!)" : "DISCHARGING (OK)";
        String brightLabel = s.screenBrightness >= 0
                ? (s.screenBrightness <= 35 ? s.screenBrightness + "/255 (Low OK)" : s.screenBrightness + "/255 (Lower recommended)")
                : "Unknown";

        tvIsolationStatus.setText(String.format(Locale.US,
                "Airplane Mode : %s\n"
                        + "Power Source  : %s\n"
                        + "Battery       : %d%% | %d mV | %.1f mA\n"
                        + "Thermal       : %.1f°C | Status: %s\n"
                        + "Brightness    : %s",
                airplaneLabel,
                powerLabel,
                s.batteryLevelPct, s.batteryVoltageMv, s.instantCurrentMa,
                s.batteryTempC, s.thermalStatusLabel,
                brightLabel
        ));
    }

    private void verifyDatasets() {
        File datasetsDir = DatasetGenerator.getDatasetsDir(this);
        DatasetGenerator.VerificationResult res = DatasetGenerator.verifyAll(datasetsDir);
        if (res.isAllValid()) {
            String customNote = res.customMp4Count > 0 ? (" (" + res.customMp4Count + " custom .mp4)") : "";
            tvDatasetStatus.setText("Verified: 16 / 16 files ready with exact sizes" + customNote);
            tvDatasetStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok));
        } else {
            tvDatasetStatus.setText(String.format(Locale.US,
                    "Missing or incomplete: %d / %d ready. Tap 'Generate Test Dataset'.",
                    res.validCount, res.totalExpected));
            tvDatasetStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn));
        }
    }

    private void startDatasetGeneration() {
        if (isGeneratingDataset) {
            return;
        }
        isGeneratingDataset = true;
        datasetCancelFlag.set(false);
        btnGenerateDataset.setEnabled(false);
        progressDataset.setVisibility(View.VISIBLE);
        progressDataset.setProgress(0);
        tvDatasetStatus.setTextColor(ContextCompat.getColor(this, R.color.md_theme_onSurface));
        tvDatasetStatus.setText("Generating 16 deterministic dataset files...");

        File datasetsDir = DatasetGenerator.getDatasetsDir(this);
        datasetExecutor.execute(() -> {
            try {
                DatasetGenerator.generateAll(datasetsDir, datasetCancelFlag,
                        (completedFiles, totalFiles, currentFileName, bytesWritten, targetBytes) -> runOnUiThread(() -> {
                            int fileFraction = targetBytes > 0 ? (int) ((bytesWritten * 100L) / targetBytes) : 0;
                            int overallPct = ((completedFiles * 100) + fileFraction) / Math.max(1, totalFiles);
                            progressDataset.setProgress(overallPct);
                            tvDatasetStatus.setText(String.format(Locale.US,
                                    "Generating (%d/%d): %s (%.1f / %.1f MB)",
                                    Math.min(completedFiles + 1, totalFiles), totalFiles, currentFileName,
                                    bytesWritten / 1_048_576.0, targetBytes / 1_048_576.0));
                        }));
                runOnUiThread(() -> {
                    isGeneratingDataset = false;
                    btnGenerateDataset.setEnabled(true);
                    progressDataset.setVisibility(View.GONE);
                    verifyDatasets();
                    Toast.makeText(this, "16 dataset files generated & verified", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isGeneratingDataset = false;
                    btnGenerateDataset.setEnabled(true);
                    progressDataset.setVisibility(View.GONE);
                    tvDatasetStatus.setText("Generation error: " + e.getMessage());
                    tvDatasetStatus.setTextColor(ContextCompat.getColor(this, R.color.status_bad));
                });
            }
        });
    }

    private BenchmarkConfig buildConfigFromUi() {
        List<DatasetType> types = new ArrayList<>();
        for (Map.Entry<DatasetType, Chip> e : typeChips.entrySet()) {
            if (e.getValue().isChecked()) types.add(e.getKey());
        }

        List<DatasetSize> sizes = new ArrayList<>();
        for (Map.Entry<DatasetSize, Chip> e : sizeChips.entrySet()) {
            if (e.getValue().isChecked()) sizes.add(e.getKey());
        }

        List<CompressionAlgorithm> comps = new ArrayList<>();
        for (Map.Entry<CompressionAlgorithm, Chip> e : compChips.entrySet()) {
            if (e.getValue().isChecked()) comps.add(e.getKey());
        }

        List<EncryptionAlgorithm> encs = new ArrayList<>();
        for (Map.Entry<EncryptionAlgorithm, Chip> e : encChips.entrySet()) {
            if (e.getValue().isChecked()) encs.add(e.getKey());
        }

        int iters = iterationOptions[getSelectedTagIndex(chipGroupIterations, 2)];
        int warmup = warmupOptions[getSelectedTagIndex(chipGroupWarmup, 1)];
        long cooldown = cooldownOptions[getSelectedTagIndex(chipGroupCooldown, 3)];

        return new BenchmarkConfig(types, sizes, comps, encs, iters, warmup, cooldown);
    }

    private int getSelectedTagIndex(ChipGroup group, int defaultIdx) {
        int checkedId = group.getCheckedChipId();
        if (checkedId != View.NO_ID) {
            View chip = group.findViewById(checkedId);
            if (chip != null && chip.getTag() instanceof Integer) {
                return (Integer) chip.getTag();
            }
        }
        return defaultIdx;
    }

    private void updateMatrixSummary() {
        BenchmarkConfig cfg = buildConfigFromUi();
        int configs = cfg.getTotalConfigurations();
        int totalRuns = cfg.getTotalMeasuredRuns();
        double minCooldownSec = (totalRuns * cfg.cooldownMs) / 1000.0;
        tvMatrixSummary.setText(String.format(Locale.US,
                "Selected: %d configs × %d iters = %d runs (+%d warmup/cfg, ~%.0f s cooldown alone)",
                configs, cfg.iterations, totalRuns, cfg.warmupIterations, minCooldownSec));
    }

    private void onStartBenchmarkClicked() {
        BenchmarkConfig config = buildConfigFromUi();
        if (config.getTotalConfigurations() == 0) {
            Toast.makeText(this, "Select at least 1 dataset type, size, compression, and encryption", Toast.LENGTH_LONG).show();
            return;
        }
        File datasetsDir = DatasetGenerator.getDatasetsDir(this);
        for (DatasetType t : config.datasetTypes) {
            for (DatasetSize s : config.datasetSizes) {
                if (!DatasetGenerator.resolveDatasetFile(datasetsDir, t, s).exists()) {
                    Toast.makeText(this, "Missing dataset file for " + t.getId() + " " + s.getId()
                            + ". Generate datasets first.", Toast.LENGTH_LONG).show();
                    return;
                }
            }
        }

        BenchmarkSessionManager.getInstance().setPendingConfig(config);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        launchBenchmarkService();
    }

    private void launchBenchmarkService() {
        Intent intent = new Intent(this, BenchmarkForegroundService.class);
        intent.setAction(BenchmarkForegroundService.ACTION_START);
        ContextCompat.startForegroundService(this, intent);
    }

    private void observeSessionState() {
        BenchmarkSessionManager.getInstance().getLiveState().observe(this, state -> {
            btnStartBenchmark.setEnabled(!state.running);
            btnStopBenchmark.setEnabled(state.running);

            if (state.totalRuns > 0) {
                progressBenchmark.setProgress((int) ((state.completedRuns * 100L) / state.totalRuns));
            } else {
                progressBenchmark.setProgress(0);
            }

            tvBenchmarkStage.setText(state.currentStepLabel);
            tvBenchmarkStatus.setText(state.errorMessage != null ? state.errorMessage : state.statusMessage);

            if (state.lastRecord != null) {
                BenchmarkRecord r = state.lastRecord;
                tvLiveMetrics.setText(String.format(Locale.US,
                        "Last: %s %s | %s + %s (iter %d, %s)\n"
                                + "Size : %d B -> Comp %d B (ratio %.4f, saved %.1f%%)\n"
                                + "Time : Comp %.2f ms | Enc %.2f ms | Total %.2f ms\n"
                                + "CPU  : Total %.2f ms | Util %.1f%% | Thrpt %.2f MB/s\n"
                                + "Power: PowerTutor %.2f mJ (%.2f mW) | Batt %.2f mJ (%.1f mA @ %d mV)\n"
                                + "Therm: %.1f°C | ThermalStatus %d | Batt %d%%",
                        r.datasetType, r.datasetSizeLabel, r.compressionAlgorithm, r.encryptionAlgorithm,
                        r.iteration, r.cryptoProvider,
                        r.originalSizeBytes, r.compressedSizeBytes, r.compressionRatio, r.spaceSavingsPct,
                        r.compressionWallMs, r.encryptionWallMs, r.totalWallMs,
                        r.totalCpuMs, r.totalCpuUtilPct, r.throughputMbPerSec,
                        r.powerTutorEnergyMj, r.powerTutorPowerMw, r.batteryEnergyMj, r.batteryCurrentMa, r.batteryVoltageMv,
                        r.batteryTempC, r.thermalStatus, r.batteryLevelPct
                ));
            }

            lastRawCsv = state.lastRawCsv;
            lastSummaryCsv = state.lastSummaryCsv;
            btnShareRawCsv.setEnabled(lastRawCsv != null && lastRawCsv.exists());
            btnShareSummaryCsv.setEnabled(lastSummaryCsv != null && lastSummaryCsv.exists());

            StringBuilder paths = new StringBuilder("Results dir: " + CsvExporter.getResultsDir(this).getAbsolutePath());
            if (lastRawCsv != null) {
                paths.append("\nRaw: ").append(lastRawCsv.getName());
            }
            if (lastSummaryCsv != null) {
                paths.append("\nSummary: ").append(lastSummaryCsv.getName());
            }
            tvCsvPaths.setText(paths.toString());

            if (state.recentRecords != null && !state.recentRecords.isEmpty()) {
                StringBuilder log = new StringBuilder();
                for (int i = state.recentRecords.size() - 1; i >= 0; i--) {
                    BenchmarkRecord rec = state.recentRecords.get(i);
                    log.append(String.format(Locale.US,
                            "#%d %s %s | %s+%s | %.2fms | %.2fMB/s | %.2fmJ | ratio=%.3f\n",
                            rec.iteration, rec.datasetType, rec.datasetSizeLabel,
                            rec.compressionAlgorithm, rec.encryptionAlgorithm,
                            rec.totalWallMs, rec.throughputMbPerSec, rec.powerTutorEnergyMj,
                            rec.compressionRatio));
                }
                tvRecentLog.setText(log.toString().trim());
            }
        });
    }

    private void shareCsvFile(File file, String chooserTitle) {
        if (file == null || !file.exists()) {
            Toast.makeText(this, "CSV file not available yet", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/csv");
        shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(shareIntent, chooserTitle));
    }
}
