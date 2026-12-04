package com.omaralmukhtar.cbebenchmark.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Debug;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.omaralmukhtar.cbebenchmark.R;
import com.omaralmukhtar.cbebenchmark.data.DatasetFile;
import com.omaralmukhtar.cbebenchmark.data.DatasetGenerator;
import com.omaralmukhtar.cbebenchmark.data.DatasetSize;
import com.omaralmukhtar.cbebenchmark.data.DatasetType;
import com.omaralmukhtar.cbebenchmark.export.CsvExporter;
import com.omaralmukhtar.cbebenchmark.metrics.BenchmarkRecord;
import com.omaralmukhtar.cbebenchmark.metrics.MetricsCollector;
import com.omaralmukhtar.cbebenchmark.pipeline.BenchmarkPipeline;
import com.omaralmukhtar.cbebenchmark.pipeline.CompressionAlgorithm;
import com.omaralmukhtar.cbebenchmark.pipeline.EncryptionAlgorithm;
import com.omaralmukhtar.cbebenchmark.ui.MainActivity;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Foreground service executing long-running empirical CBE benchmark sweeps on a dedicated
 * worker thread with PARTIAL_WAKE_LOCK to prevent CPU sleep/throttling on Android 15.
 */
public final class BenchmarkForegroundService extends Service {

    public static final String ACTION_START = "com.omaralmukhtar.cbebenchmark.ACTION_START";
    public static final String ACTION_STOP = "com.omaralmukhtar.cbebenchmark.ACTION_STOP";

    private static final String CHANNEL_ID = "cbe_benchmark_channel";
    private static final int NOTIFICATION_ID = 1001;

    private Thread workerThread;
    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            BenchmarkSessionManager.getInstance().requestCancel();
            updateNotification("Stopping benchmark...", 0, 0);
            return START_NOT_STICKY;
        }

        BenchmarkConfig config = BenchmarkSessionManager.getInstance().getPendingConfig();
        if (config == null || config.getTotalMeasuredRuns() <= 0) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (workerThread != null && workerThread.isAlive()) {
            return START_NOT_STICKY;
        }

        BenchmarkSessionManager.getInstance().resetCancel();

        Notification initialNotification = buildNotification("Initializing CBE benchmark...", 0, config.getTotalMeasuredRuns());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, initialNotification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, initialNotification);
        }

        workerThread = new Thread(() -> runBenchmarkSweep(config), "CBE-Benchmark-Worker");
        workerThread.setPriority(Thread.MAX_PRIORITY);
        workerThread.start();

        return START_NOT_STICKY;
    }

    private void runBenchmarkSweep(BenchmarkConfig config) {
        BenchmarkSessionManager session = BenchmarkSessionManager.getInstance();
        acquireWakeLock();

        String runId = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        File datasetsDir = DatasetGenerator.getDatasetsDir(this);
        File resultsDir = CsvExporter.getResultsDir(this);

        BenchmarkPipeline pipeline = new BenchmarkPipeline(getCacheDir(), Debug::threadCpuTimeNanos);
        MetricsCollector metricsCollector = new MetricsCollector(this);

        List<BenchmarkRecord> allRecords = new ArrayList<>();
        int totalRuns = config.getTotalMeasuredRuns();
        int completedRuns = 0;
        File rawCsvFile = null;
        File summaryCsvFile = null;
        BenchmarkRecord lastRecord = null;

        try (CsvExporter.IncrementalRawCsvWriter rawWriter = new CsvExporter.IncrementalRawCsvWriter(resultsDir, runId)) {
            rawCsvFile = rawWriter.getFile();

            for (DatasetType type : config.datasetTypes) {
                for (DatasetSize size : config.datasetSizes) {
                    DatasetFile datasetFile = DatasetGenerator.resolveDatasetFile(datasetsDir, type, size);
                    if (!datasetFile.exists()) {
                        throw new IllegalStateException("Dataset file missing: " + datasetFile.getFile().getName()
                                + ". Tap 'Generate Test Dataset' first.");
                    }

                    for (CompressionAlgorithm comp : config.compressions) {
                        for (EncryptionAlgorithm enc : config.encryptions) {
                            if (session.isCancelRequested()) {
                                break;
                            }

                            String configLabel = String.format(Locale.US, "%s %s | %s + %s",
                                    type.getId(), size.getId(), comp.getId(), enc.getId());

                            // Unrecorded warm-up runs to stabilize ART JIT & I/O page cache behavior
                            for (int w = 1; w <= config.warmupIterations; w++) {
                                if (session.isCancelRequested()) {
                                    break;
                                }
                                session.postState(new BenchmarkSessionManager.UiState(
                                        true, completedRuns, totalRuns,
                                        configLabel,
                                        "Warm-up " + w + "/" + config.warmupIterations + "...",
                                        lastRecord, rawCsvFile, null,
                                        BenchmarkSessionManager.tailCopy(allRecords, 12), null
                                ));
                                pipeline.executeIteration(datasetFile.getFile(), comp, enc);
                                sleepWithCancelCheck(Math.min(500L, config.cooldownMs), session);
                            }

                            // Measured iterations
                            for (int iter = 1; iter <= config.iterations; iter++) {
                                if (session.isCancelRequested()) {
                                    break;
                                }

                                String statusMsg = String.format(Locale.US, "Iteration %d / %d", iter, config.iterations);
                                session.postState(new BenchmarkSessionManager.UiState(
                                        true, completedRuns, totalRuns,
                                        configLabel, statusMsg,
                                        lastRecord, rawCsvFile, null,
                                        BenchmarkSessionManager.tailCopy(allRecords, 12), null
                                ));
                                updateNotification(configLabel + " (" + statusMsg + ")", completedRuns, totalRuns);

                                MetricsCollector.BatterySnapshot startSnap = metricsCollector.captureSnapshot();
                                MetricsCollector.ActiveCurrentSampler sampler = metricsCollector.startCurrentSampling();
                                BenchmarkPipeline.StageExecutionResult execResult;
                                MetricsCollector.SampleSummary sampleSummary;
                                try {
                                    execResult = pipeline.executeIteration(datasetFile.getFile(), comp, enc);
                                } finally {
                                    sampleSummary = sampler.stopAndSummarize();
                                }
                                MetricsCollector.BatterySnapshot endSnap = metricsCollector.captureSnapshot();

                                BenchmarkRecord record = metricsCollector.buildRecord(
                                        runId, iter, datasetFile, comp, enc, execResult,
                                        startSnap, endSnap, sampleSummary
                                );
                                rawWriter.writeRecord(record);
                                allRecords.add(record);
                                lastRecord = record;
                                completedRuns++;

                                session.postState(new BenchmarkSessionManager.UiState(
                                        true, completedRuns, totalRuns,
                                        configLabel,
                                        String.format(Locale.US, "Done %d/%d | %.2f ms | %.2f MB/s | %.2f mJ",
                                                completedRuns, totalRuns, record.totalWallMs,
                                                record.throughputMbPerSec, record.powerTutorEnergyMj),
                                        lastRecord, rawCsvFile, null,
                                        BenchmarkSessionManager.tailCopy(allRecords, 12), null
                                ));

                                if (config.cooldownMs > 0 && !session.isCancelRequested()) {
                                    boolean hasMoreWork = completedRuns < totalRuns;
                                    if (hasMoreWork) {
                                        session.postState(new BenchmarkSessionManager.UiState(
                                                true, completedRuns, totalRuns,
                                                configLabel,
                                                String.format(Locale.US, "Thermal cooldown (%d ms) | Temp: %.1f°C",
                                                        config.cooldownMs, record.batteryTempC),
                                                lastRecord, rawCsvFile, null,
                                                BenchmarkSessionManager.tailCopy(allRecords, 12), null
                                        ));
                                        sleepWithCancelCheck(config.cooldownMs, session);
                                    }
                                }
                            }
                        }
                        if (session.isCancelRequested()) break;
                    }
                    if (session.isCancelRequested()) break;
                }
                if (session.isCancelRequested()) break;
            }

            if (!allRecords.isEmpty()) {
                summaryCsvFile = CsvExporter.writeSummaryCsv(resultsDir, runId, allRecords);
            }

            String finalStatus = session.isCancelRequested()
                    ? String.format(Locale.US, "Cancelled (%d/%d runs saved to CSV)", completedRuns, totalRuns)
                    : String.format(Locale.US, "Completed %d/%d runs", completedRuns, totalRuns);

            session.postState(new BenchmarkSessionManager.UiState(
                    false, completedRuns, totalRuns,
                    session.isCancelRequested() ? "Cancelled" : "Completed",
                    finalStatus,
                    lastRecord, rawCsvFile, summaryCsvFile,
                    BenchmarkSessionManager.tailCopy(allRecords, 20), null
            ));
        } catch (Exception e) {
            session.postState(new BenchmarkSessionManager.UiState(
                    false, completedRuns, totalRuns,
                    "Error",
                    "Benchmark failed: " + e.getMessage(),
                    lastRecord, rawCsvFile, summaryCsvFile,
                    BenchmarkSessionManager.tailCopy(allRecords, 20),
                    e.getClass().getSimpleName() + ": " + e.getMessage()
            ));
        } finally {
            releaseWakeLock();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    private static void sleepWithCancelCheck(long durationMs, BenchmarkSessionManager session) {
        long deadline = System.currentTimeMillis() + durationMs;
        while (!session.isCancelRequested()) {
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) {
                break;
            }
            try {
                Thread.sleep(Math.min(100L, remaining));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void acquireWakeLock() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CbeEnergyBenchmark:BenchmarkWakeLock");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(4 * 60 * 60 * 1000L); // 4-hour safety cap
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription(getString(R.string.notification_channel_desc));
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.createNotificationChannel(channel);
        }
    }

    private void updateNotification(String contentText, int progress, int max) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, buildNotification(contentText, progress, max));
        }
    }

    private Notification buildNotification(String contentText, int progress, int max) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent contentPendingIntent = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, BenchmarkForegroundService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(contentText)
                .setContentIntent(contentPendingIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(0, "Stop", stopPendingIntent);

        if (max > 0) {
            builder.setProgress(max, progress, false);
        } else {
            builder.setProgress(0, 0, true);
        }
        return builder.build();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        BenchmarkSessionManager.getInstance().requestCancel();
        releaseWakeLock();
        super.onDestroy();
    }
}
