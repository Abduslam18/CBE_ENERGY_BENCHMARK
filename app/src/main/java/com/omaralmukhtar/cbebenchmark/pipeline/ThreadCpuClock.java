package com.omaralmukhtar.cbebenchmark.pipeline;

/**
 * Abstraction for per-thread microprocessor CPU time in nanoseconds.
 * Uses android.os.Debug.threadCpuTimeNanos() on Android devices.
 */
public interface ThreadCpuClock {
    long threadCpuTimeNanos();
}
