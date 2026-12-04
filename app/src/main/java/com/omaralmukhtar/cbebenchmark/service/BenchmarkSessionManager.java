package com.omaralmukhtar.cbebenchmark.service;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.omaralmukhtar.cbebenchmark.metrics.BenchmarkRecord;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Process-wide observable state bridge between BenchmarkForegroundService and MainActivity.
 */
public final class BenchmarkSessionManager {

    private static final BenchmarkSessionManager INSTANCE = new BenchmarkSessionManager();

    public static final class UiState {
        public final boolean running;
        public final int completedRuns;
        public final int totalRuns;
        public final String currentStepLabel;
        public final String statusMessage;
        public final BenchmarkRecord lastRecord;
        public final File lastRawCsv;
        public final File lastSummaryCsv;
        public final List<BenchmarkRecord> recentRecords;
        public final String errorMessage;

        public UiState(
                boolean running,
                int completedRuns,
                int totalRuns,
                String currentStepLabel,
                String statusMessage,
                BenchmarkRecord lastRecord,
                File lastRawCsv,
                File lastSummaryCsv,
                List<BenchmarkRecord> recentRecords,
                String errorMessage
        ) {
            this.running = running;
            this.completedRuns = completedRuns;
            this.totalRuns = totalRuns;
            this.currentStepLabel = currentStepLabel;
            this.statusMessage = statusMessage;
            this.lastRecord = lastRecord;
            this.lastRawCsv = lastRawCsv;
            this.lastSummaryCsv = lastSummaryCsv;
            this.recentRecords = recentRecords;
            this.errorMessage = errorMessage;
        }
    }

    private final MutableLiveData<UiState> liveState = new MutableLiveData<>(
            new UiState(false, 0, 0, "Idle", "Ready to benchmark", null, null, null, Collections.emptyList(), null)
    );

    private volatile BenchmarkConfig pendingConfig;
    private volatile boolean cancelRequested = false;

    private BenchmarkSessionManager() {
    }

    public static BenchmarkSessionManager getInstance() {
        return INSTANCE;
    }

    public LiveData<UiState> getLiveState() {
        return liveState;
    }

    public BenchmarkConfig getPendingConfig() {
        return pendingConfig;
    }

    public void setPendingConfig(BenchmarkConfig config) {
        this.pendingConfig = config;
        this.cancelRequested = false;
    }

    public void requestCancel() {
        this.cancelRequested = true;
    }

    public boolean isCancelRequested() {
        return cancelRequested;
    }

    public void resetCancel() {
        this.cancelRequested = false;
    }

    public void postState(UiState state) {
        liveState.postValue(state);
    }

    public static List<BenchmarkRecord> tailCopy(List<BenchmarkRecord> all, int maxItems) {
        int start = Math.max(0, all.size() - maxItems);
        return new ArrayList<>(all.subList(start, all.size()));
    }
}
