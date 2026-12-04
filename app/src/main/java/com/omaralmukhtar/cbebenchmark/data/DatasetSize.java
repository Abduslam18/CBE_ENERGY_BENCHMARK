package com.omaralmukhtar.cbebenchmark.data;

/**
 * Exact dataset payload sizes required by the study methodology.
 */
public enum DatasetSize {
    SIZE_100KB("100KB", 102_400L, "100 KB"),
    SIZE_1MB("1MB", 1_048_576L, "1 MB"),
    SIZE_10MB("10MB", 10_485_760L, "10 MB"),
    SIZE_50MB("50MB", 52_428_800L, "50 MB");

    private final String id;
    private final long bytes;
    private final String displayName;

    DatasetSize(String id, long bytes, String displayName) {
        this.id = id;
        this.bytes = bytes;
        this.displayName = displayName;
    }

    public String getId() {
        return id;
    }

    public long getBytes() {
        return bytes;
    }

    public String getDisplayName() {
        return displayName;
    }
}
