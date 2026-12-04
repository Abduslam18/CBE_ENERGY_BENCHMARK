# CBE Energy Benchmark (Android / Java)

**An Empirical Evaluation of Data Compression and Encryption Algorithms: A Study of Performance and Energy Efficiency on an Android Phone**

Native Android benchmarking application written in **Java** (API 28–35, Java 17) built for physical-device empirical evaluation of Compression-Before-Encryption (CBE) pipelines vs. direct encryption on **Samsung Galaxy A56 (Android 15 / ARM64)**.

## Features

- **Compression Algorithms (4 modes):**
  - `NONE` (Direct encryption baseline)
  - `DEFLATE` (`java.util.zip.DeflaterOutputStream`)
  - `GZIP` (`java.util.zip.GZIPOutputStream`)
  - `BWT` (`org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream`)
- **Symmetric Encryption Algorithms (6 configurations):**
  - `AES-128-GCM`, `AES-256-GCM` (`AES/GCM/NoPadding`, 12-byte IV, 128-bit tag)
  - `AES-128-CBC`, `AES-256-CBC` (`AES/CBC/PKCS5Padding`, 16-byte IV)
  - `ChaCha20-Poly1305` (256-bit key, 12-byte nonce)
  - `Blowfish-128-CBC` (`Blowfish/CBC/PKCS5Padding` via explicitly instantiated `BouncyCastleProvider` 1.79)
- **Memory-Safe Streaming Pipeline (`64 KB` buffer):**
  - Two cleanly timed stages (`Compression` -> `temp_compressed.bin`, `Encryption` -> `CountingOutputStream`) with key/IV generation outside timed blocks to prevent heap OOM and flash I/O bottlenecks on `50 MB` payloads.
- **Deterministic 16-File Dataset Generator:**
  - `TEXT` (`.txt`), `JSON` (`.json`), `IMAGE_BMP` (`.bmp` 24-bit), `MULTIMEDIA` (`.bin` / optional `.mp4` override) × `100 KB`, `1 MB`, `10 MB`, `50 MB`.
- **CPU, Battery & Thermal Instrumentation:**
  - Wall-clock time (`System.nanoTime()`), kernel thread CPU time (`Debug.threadCpuTimeNanos()`), CPU frequency, `BatteryManager` current/voltage sampling (`80 ms` interval), PowerTutor linear CPU energy model (`mJ`), `PowerManager.getCurrentThermalStatus()`, and Airplane/charging isolation checks.
- **Foreground Service & CSV Export:**
  - `PARTIAL_WAKE_LOCK`, JIT warm-up iterations, configurable inter-iteration thermal cooldown (`0–3000 ms`), incremental `benchmark_raw_*.csv`, and aggregated `benchmark_summary_*.csv`.

## Building & Testing

```bash
cd CbeEnergyBenchmark
./gradlew testDebugUnitTest assembleDebug
```

## Empirical Results (`empirical_results/`)

Contains verified Samsung Galaxy A56 experimental logs (`384` configurations × `5` iterations = `1,920` runs, `0` charging rows, `0` thermal throttling):
- `empirical_results/benchmark_summary_20261204_175240.csv`
- `empirical_results/benchmark_raw_20261204_175240.csv`
