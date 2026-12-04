package com.omaralmukhtar.cbebenchmark.pipeline;

/**
 * Supported lossless compression modes for the CBE pipeline and direct baseline.
 */
public enum CompressionAlgorithm {
    NONE("NONE", "None (Direct Baseline)"),
    DEFLATE("DEFLATE", "DEFLATE (DeflaterOutputStream)"),
    GZIP("GZIP", "GZIP (GZIPOutputStream)"),
    BWT("BWT", "BWT (BZip2 / Commons Compress)");

    private final String id;
    private final String displayName;

    CompressionAlgorithm(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }
}
