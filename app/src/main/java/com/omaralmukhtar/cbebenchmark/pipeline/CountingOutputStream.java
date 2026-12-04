package com.omaralmukhtar.cbebenchmark.pipeline;

import java.io.OutputStream;

/**
 * Lightweight sink OutputStream that counts encrypted output bytes and discards data
 * immediately to prevent flash storage bottlenecks and wear during 50 MB benchmarks.
 */
public final class CountingOutputStream extends OutputStream {

    private long byteCount = 0L;

    @Override
    public void write(int b) {
        byteCount++;
    }

    @Override
    public void write(byte[] b, int off, int len) {
        if (b == null) {
            throw new NullPointerException("Buffer cannot be null");
        }
        if (off < 0 || len < 0 || off + len > b.length) {
            throw new IndexOutOfBoundsException("Invalid offset/length");
        }
        byteCount += len;
    }

    public long getByteCount() {
        return byteCount;
    }
}
