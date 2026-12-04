package com.omaralmukhtar.cbebenchmark.data;

/**
 * Supported dataset payload types for the empirical CBE study.
 */
public enum DatasetType {
    TEXT("TEXT", ".txt", "Text"),
    JSON("JSON", ".json", "JSON"),
    IMAGE_BMP("IMAGE_BMP", ".bmp", "BMP Image"),
    MULTIMEDIA("MULTIMEDIA", ".bin", "Multimedia");

    private final String id;
    private final String extension;
    private final String displayName;

    DatasetType(String id, String extension, String displayName) {
        this.id = id;
        this.extension = extension;
        this.displayName = displayName;
    }

    public String getId() {
        return id;
    }

    public String getExtension() {
        return extension;
    }

    public String getDisplayName() {
        return displayName;
    }
}
