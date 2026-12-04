package com.omaralmukhtar.cbebenchmark.data;

import java.io.File;

/**
 * Descriptor for a resolved dataset file on disk.
 */
public final class DatasetFile {
    private final DatasetType type;
    private final DatasetSize size;
    private final File file;
    private final boolean customOverride;

    public DatasetFile(DatasetType type, DatasetSize size, File file, boolean customOverride) {
        this.type = type;
        this.size = size;
        this.file = file;
        this.customOverride = customOverride;
    }

    public DatasetType getType() {
        return type;
    }

    public DatasetSize getSize() {
        return size;
    }

    public File getFile() {
        return file;
    }

    public boolean isCustomOverride() {
        return customOverride;
    }

    public boolean existsWithExactSize() {
        return file.exists() && file.isFile() && file.length() == size.getBytes();
    }

    public boolean exists() {
        return file.exists() && file.isFile() && file.length() > 0;
    }
}
