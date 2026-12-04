package com.omaralmukhtar.cbebenchmark.service;

import com.omaralmukhtar.cbebenchmark.data.DatasetSize;
import com.omaralmukhtar.cbebenchmark.data.DatasetType;
import com.omaralmukhtar.cbebenchmark.pipeline.CompressionAlgorithm;
import com.omaralmukhtar.cbebenchmark.pipeline.EncryptionAlgorithm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable benchmark sweep configuration.
 */
public final class BenchmarkConfig {
    public final List<DatasetType> datasetTypes;
    public final List<DatasetSize> datasetSizes;
    public final List<CompressionAlgorithm> compressions;
    public final List<EncryptionAlgorithm> encryptions;
    public final int iterations;
    public final int warmupIterations;
    public final long cooldownMs;

    public BenchmarkConfig(
            List<DatasetType> datasetTypes,
            List<DatasetSize> datasetSizes,
            List<CompressionAlgorithm> compressions,
            List<EncryptionAlgorithm> encryptions,
            int iterations,
            int warmupIterations,
            long cooldownMs
    ) {
        this.datasetTypes = Collections.unmodifiableList(new ArrayList<>(datasetTypes));
        this.datasetSizes = Collections.unmodifiableList(new ArrayList<>(datasetSizes));
        this.compressions = Collections.unmodifiableList(new ArrayList<>(compressions));
        this.encryptions = Collections.unmodifiableList(new ArrayList<>(encryptions));
        this.iterations = Math.max(1, iterations);
        this.warmupIterations = Math.max(0, warmupIterations);
        this.cooldownMs = Math.max(0L, cooldownMs);
    }

    public int getTotalConfigurations() {
        return datasetTypes.size() * datasetSizes.size() * compressions.size() * encryptions.size();
    }

    public int getTotalMeasuredRuns() {
        return getTotalConfigurations() * iterations;
    }
}
