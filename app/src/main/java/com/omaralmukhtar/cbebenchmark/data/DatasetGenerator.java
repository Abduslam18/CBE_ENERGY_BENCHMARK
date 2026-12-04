package com.omaralmukhtar.cbebenchmark.data;

import android.content.Context;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Deterministic, streaming generator for the 16 test dataset files (4 types x 4 sizes).
 * Uses a 64 KB buffer to generate up to 50 MB files without large heap allocations.
 */
public final class DatasetGenerator {

    public static final int STREAM_BUFFER_SIZE = 64 * 1024;
    private static final String[] ENGLISH_PARAGRAPHS = {
            "Mobile computing platforms execute cryptographic primitives and lossless compression routines under strict thermal and battery constraints. Measuring wall-clock latency alongside thread-level microprocessor execution time reveals how algorithmic complexity translates into real energy drain on ARM64 smartphones.\n\n",
            "When redundant textual or structured telemetry payloads pass through a Compression-Before-Encryption pipeline, the reduced byte volume directly lowers the number of block cipher rounds and authenticated tag evaluations required during subsequent encryption.\n\n",
            "In contrast, pre-compressed multimedia streams exhibit high Shannon entropy, offering negligible compressibility while still incurring compressor dictionary construction and Huffman or Burrows-Wheeler transform overhead prior to symmetric encryption.\n\n",
            "Authenticated encryption ciphers such as AES-GCM and ChaCha20-Poly1305 provide both confidentiality and integrity verification in a single pass, whereas legacy block modes like CBC require separate message authentication if integrity protection is mandated by the security architecture.\n\n",
            "On modern ARMv8-A and ARMv9 processors with hardware cryptographic extensions, AES-128 and AES-256 achieve high throughput per watt, while software-friendly ARX designs like ChaCha20 maintain predictable constant-time behavior across varied mobile chipsets.\n\n",
            "Experimental isolation on physical Android hardware requires airplane mode, fixed minimum display luminance, background process restraint, and thermal cooldown intervals between consecutive iterations to avoid CPU frequency throttling.\n\n"
    };

    private DatasetGenerator() {
    }

    public interface ProgressListener {
        void onProgress(int completedFiles, int totalFiles, String currentFileName, long bytesWritten, long targetBytes);
    }

    public static File getDatasetsDir(Context context) {
        File dir = context.getExternalFilesDir("datasets");
        if (dir == null) {
            dir = new File(context.getFilesDir(), "datasets");
        }
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static String getCanonicalFileName(DatasetType type, DatasetSize size) {
        return type.getId().toLowerCase(Locale.US) + "_" + size.getId() + type.getExtension();
    }

    /**
     * Resolves a dataset file in the datasets directory.
     * For MULTIMEDIA, if the user placed a real .mp4 file named multimedia_<size>.mp4, it takes precedence.
     */
    public static DatasetFile resolveDatasetFile(File datasetsDir, DatasetType type, DatasetSize size) {
        if (type == DatasetType.MULTIMEDIA) {
            File mp4Override = new File(datasetsDir, "multimedia_" + size.getId() + ".mp4");
            if (mp4Override.exists() && mp4Override.isFile() && mp4Override.length() > 0) {
                return new DatasetFile(type, size, mp4Override, true);
            }
        }
        File canonical = new File(datasetsDir, getCanonicalFileName(type, size));
        return new DatasetFile(type, size, canonical, false);
    }

    public static List<DatasetFile> listAllDatasetFiles(File datasetsDir) {
        List<DatasetFile> list = new ArrayList<>(16);
        for (DatasetType type : DatasetType.values()) {
            for (DatasetSize size : DatasetSize.values()) {
                list.add(resolveDatasetFile(datasetsDir, type, size));
            }
        }
        return list;
    }

    public static VerificationResult verifyAll(File datasetsDir) {
        List<DatasetFile> files = listAllDatasetFiles(datasetsDir);
        int exactCount = 0;
        int customMp4Count = 0;
        List<String> missingOrInvalid = new ArrayList<>();
        for (DatasetFile df : files) {
            if (df.isCustomOverride()) {
                customMp4Count++;
                exactCount++;
            } else if (df.existsWithExactSize()) {
                exactCount++;
            } else {
                missingOrInvalid.add(df.getFile().getName() + " (" + df.getFile().length() + "/" + df.getSize().getBytes() + " B)");
            }
        }
        return new VerificationResult(files.size(), exactCount, customMp4Count, missingOrInvalid);
    }

    public static void generateAll(File datasetsDir, AtomicBoolean cancelled, ProgressListener listener) throws IOException {
        if (!datasetsDir.exists() && !datasetsDir.mkdirs()) {
            throw new IOException("Failed to create datasets directory: " + datasetsDir.getAbsolutePath());
        }
        DatasetType[] types = DatasetType.values();
        DatasetSize[] sizes = DatasetSize.values();
        int totalFiles = types.length * sizes.length;
        int index = 0;

        for (DatasetType type : types) {
            for (DatasetSize size : sizes) {
                if (cancelled != null && cancelled.get()) {
                    return;
                }
                final int currentIndex = index;
                File target = new File(datasetsDir, getCanonicalFileName(type, size));
                generateSingleFile(target, type, size, cancelled, (bytesWritten, targetBytes) -> {
                    if (listener != null) {
                        listener.onProgress(currentIndex, totalFiles, target.getName(), bytesWritten, targetBytes);
                    }
                });
                index++;
                if (listener != null) {
                    listener.onProgress(index, totalFiles, target.getName(), size.getBytes(), size.getBytes());
                }
            }
        }
    }

    public static void generateSingleFile(
            File targetFile,
            DatasetType type,
            DatasetSize size,
            AtomicBoolean cancelled,
            SingleFileProgressListener progressListener
    ) throws IOException {
        long targetBytes = size.getBytes();
        File tempFile = new File(targetFile.getParentFile(), targetFile.getName() + ".tmp");

        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(tempFile), STREAM_BUFFER_SIZE)) {
            switch (type) {
                case TEXT:
                    writeTextPayload(out, targetBytes, cancelled, progressListener);
                    break;
                case JSON:
                    writeJsonPayload(out, targetBytes, cancelled, progressListener);
                    break;
                case IMAGE_BMP:
                    writeBmpPayload(out, size, cancelled, progressListener);
                    break;
                case MULTIMEDIA:
                    writeMultimediaPayload(out, targetBytes, size.ordinal(), cancelled, progressListener);
                    break;
            }
            out.flush();
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
            throw e;
        }

        if (cancelled != null && cancelled.get()) {
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
            return;
        }

        if (targetFile.exists() && !targetFile.delete()) {
            throw new IOException("Cannot overwrite existing file: " + targetFile.getAbsolutePath());
        }
        if (!tempFile.renameTo(targetFile)) {
            throw new IOException("Cannot rename temp dataset file to: " + targetFile.getAbsolutePath());
        }
        if (targetFile.length() != targetBytes) {
            throw new IOException("Generated size mismatch for " + targetFile.getName()
                    + ": expected " + targetBytes + " bytes, got " + targetFile.length());
        }
    }

    private interface SingleFileProgressListener {
        void onBytesWritten(long written, long total);
    }

    private static void writeTextPayload(
            OutputStream out,
            long targetBytes,
            AtomicBoolean cancelled,
            SingleFileProgressListener progressListener
    ) throws IOException {
        long written = 0;
        int section = 1;
        int paraIdx = 0;
        long nextReport = STREAM_BUFFER_SIZE;

        while (written < targetBytes) {
            if (cancelled != null && cancelled.get()) {
                return;
            }
            String block = String.format(Locale.US, "Section %05d - Empirical Mobile Telemetry\n%s",
                    section++, ENGLISH_PARAGRAPHS[paraIdx % ENGLISH_PARAGRAPHS.length]);
            paraIdx++;
            byte[] bytes = block.getBytes(StandardCharsets.UTF_8);
            int toWrite = (int) Math.min(bytes.length, targetBytes - written);
            out.write(bytes, 0, toWrite);
            written += toWrite;

            if (progressListener != null && written >= nextReport) {
                progressListener.onBytesWritten(written, targetBytes);
                nextReport = written + STREAM_BUFFER_SIZE * 4L;
            }
        }
    }

    private static void writeJsonPayload(
            OutputStream out,
            long targetBytes,
            AtomicBoolean cancelled,
            SingleFileProgressListener progressListener
    ) throws IOException {
        byte[] openBracket = "[\n".getBytes(StandardCharsets.UTF_8);
        byte[] closeBracket = "\n]\n".getBytes(StandardCharsets.UTF_8);
        out.write(openBracket);
        long written = openBracket.length;

        long recordId = 1;
        boolean first = true;
        long nextReport = STREAM_BUFFER_SIZE;
        long reserveForClosing = 260;

        while (written + reserveForClosing < targetBytes) {
            if (cancelled != null && cancelled.get()) {
                return;
            }
            String record = buildJsonRecord(recordId, !first);
            byte[] bytes = record.getBytes(StandardCharsets.UTF_8);
            if (written + bytes.length + closeBracket.length > targetBytes) {
                break;
            }
            out.write(bytes);
            written += bytes.length;
            first = false;
            recordId++;

            if (progressListener != null && written >= nextReport) {
                progressListener.onBytesWritten(written, targetBytes);
                nextReport = written + STREAM_BUFFER_SIZE * 4L;
            }
        }

        // Pad remaining bytes cleanly inside a valid closing JSON record or trailing spaces
        long remaining = targetBytes - written - closeBracket.length;
        if (remaining > 0) {
            String prefix = (first ? "" : ",\n") + "{\"id\":" + recordId + ",\"pad\":\"";
            String suffix = "\"}";
            int overhead = prefix.length() + suffix.length();
            if (remaining >= overhead) {
                int padChars = (int) (remaining - overhead);
                out.write(prefix.getBytes(StandardCharsets.UTF_8));
                writeRepeatedAscii(out, (byte) 'x', padChars);
                out.write(suffix.getBytes(StandardCharsets.UTF_8));
                written += remaining;
            } else {
                writeRepeatedAscii(out, (byte) ' ', (int) remaining);
                written += remaining;
            }
        }

        out.write(closeBracket);
        written += closeBracket.length;
        if (written != targetBytes) {
            throw new IOException("JSON exact-size calculation mismatch: " + written + " != " + targetBytes);
        }
    }

    private static String buildJsonRecord(long id, boolean leadingComma) {
        int sec = (int) (id % 60);
        int min = (int) ((id / 60) % 60);
        int hr = (int) ((id / 3600) % 24);
        int mv = 3750 + (int) ((id * 17) % 550);
        int ua = -(250_000 + (int) ((id * 131) % 600_000));
        double temp = 28.0 + ((id * 7) % 120) / 10.0;
        String algo = (id % 2 == 0) ? "AES-256-GCM" : "ChaCha20-Poly1305";
        return String.format(Locale.US,
                "%s{\"id\":%d,\"ts\":\"2026-11-01T%02d:%02d:%02dZ\",\"device\":{\"model\":\"SM-A566B\",\"api\":35,\"abi\":\"arm64-v8a\"},\"telemetry\":{\"voltageMv\":%d,\"currentUa\":%d,\"tempC\":%.1f,\"cipher\":\"%s\"}}",
                leadingComma ? ",\n" : "", id, hr, min, sec, mv, ua, temp, algo);
    }

    private static void writeBmpPayload(
            OutputStream out,
            DatasetSize size,
            AtomicBoolean cancelled,
            SingleFileProgressListener progressListener
    ) throws IOException {
        long targetBytes = size.getBytes();
        int width;
        int height;
        switch (size) {
            case SIZE_100KB:
                width = 184;
                height = 185;
                break;
            case SIZE_1MB:
                width = 592;
                height = 590;
                break;
            case SIZE_10MB:
                width = 1868;
                height = 1871;
                break;
            case SIZE_50MB:
            default:
                width = 4180;
                height = 4180;
                break;
        }
        // Width is divisible by 4, so rowStride = width * 3 is also divisible by 4 (no row padding needed).
        int rowStride = width * 3;
        long imageBytes = (long) rowStride * height;
        long trailingBytes = targetBytes - 54L - imageBytes;
        if (trailingBytes < 0) {
            throw new IOException("Invalid BMP geometry for size " + size);
        }

        ByteBuffer header = ByteBuffer.allocate(54).order(ByteOrder.LITTLE_ENDIAN);
        // BITMAPFILEHEADER (14 bytes)
        header.put((byte) 'B');
        header.put((byte) 'M');
        header.putInt((int) targetBytes);
        header.putShort((short) 0);
        header.putShort((short) 0);
        header.putInt(54);
        // BITMAPINFOHEADER (40 bytes)
        header.putInt(40);
        header.putInt(width);
        header.putInt(height);
        header.putShort((short) 1);
        header.putShort((short) 24);
        header.putInt(0); // BI_RGB (uncompressed)
        header.putInt((int) imageBytes);
        header.putInt(2835); // 72 DPI
        header.putInt(2835);
        header.putInt(0);
        header.putInt(0);

        out.write(header.array());

        byte[] rowBuf = new byte[rowStride];
        long written = 54L;
        long nextReport = STREAM_BUFFER_SIZE * 4L;

        for (int y = 0; y < height; y++) {
            if (cancelled != null && cancelled.get()) {
                return;
            }
            int gBase = (y * 255) / Math.max(1, height - 1);
            for (int x = 0; x < width; x++) {
                int offset = x * 3;
                int r = (x * 255) / Math.max(1, width - 1);
                int b = ((x ^ y) & 0x3F) + 96;
                int g = (gBase + ((x / 16 + y / 16) % 2 == 0 ? 18 : 0)) & 0xFF;
                rowBuf[offset] = (byte) b;
                rowBuf[offset + 1] = (byte) g;
                rowBuf[offset + 2] = (byte) r;
            }
            out.write(rowBuf);
            written += rowStride;

            if (progressListener != null && written >= nextReport) {
                progressListener.onBytesWritten(written, targetBytes);
                nextReport = written + STREAM_BUFFER_SIZE * 8L;
            }
        }

        if (trailingBytes > 0) {
            writeRepeatedAscii(out, (byte) 0, (int) trailingBytes);
        }
    }

    private static void writeMultimediaPayload(
            OutputStream out,
            long targetBytes,
            int seedSalt,
            AtomicBoolean cancelled,
            SingleFileProgressListener progressListener
    ) throws IOException {
        Random random = new Random(0x5A17_A560_2026L + seedSalt);
        byte[] buffer = new byte[STREAM_BUFFER_SIZE];
        long written = 0;
        long nextReport = STREAM_BUFFER_SIZE * 4L;

        while (written < targetBytes) {
            if (cancelled != null && cancelled.get()) {
                return;
            }
            int chunk = (int) Math.min(buffer.length, targetBytes - written);
            random.nextBytes(buffer);
            out.write(buffer, 0, chunk);
            written += chunk;

            if (progressListener != null && written >= nextReport) {
                progressListener.onBytesWritten(written, targetBytes);
                nextReport = written + STREAM_BUFFER_SIZE * 8L;
            }
        }
    }

    private static void writeRepeatedAscii(OutputStream out, byte value, int count) throws IOException {
        byte[] chunk = new byte[Math.min(STREAM_BUFFER_SIZE, Math.max(1, count))];
        Arrays.fill(chunk, value);
        int remaining = count;
        while (remaining > 0) {
            int n = Math.min(chunk.length, remaining);
            out.write(chunk, 0, n);
            remaining -= n;
        }
    }

    public static final class VerificationResult {
        public final int totalExpected;
        public final int validCount;
        public final int customMp4Count;
        public final List<String> issues;

        public VerificationResult(int totalExpected, int validCount, int customMp4Count, List<String> issues) {
            this.totalExpected = totalExpected;
            this.validCount = validCount;
            this.customMp4Count = customMp4Count;
            this.issues = issues;
        }

        public boolean isAllValid() {
            return validCount == totalExpected && issues.isEmpty();
        }
    }
}
