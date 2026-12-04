package com.omaralmukhtar.cbebenchmark.pipeline;

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.spec.AlgorithmParameterSpec;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

import javax.crypto.Cipher;
import javax.crypto.CipherOutputStream;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Streaming two-stage Compression-Before-Encryption (CBE) and Direct Baseline engine.
 * Uses a 64 KB buffer to avoid heap OOM on 50 MB payloads and generates keys/IVs outside timed blocks.
 */
public final class BenchmarkPipeline {

    public static final int STREAM_BUFFER_SIZE = 64 * 1024;
    private static final String TEMP_COMPRESSED_FILENAME = "temp_compressed.bin";

    private final File cacheDir;
    private final BouncyCastleProvider bcProvider;
    private final SecureRandom secureRandom;
    private final ThreadCpuClock cpuClock;
    private final byte[] ioBuffer;

    public BenchmarkPipeline(File cacheDir, ThreadCpuClock cpuClock) {
        this.cacheDir = cacheDir;
        this.bcProvider = new BouncyCastleProvider();
        this.secureRandom = new SecureRandom();
        this.cpuClock = cpuClock;
        this.ioBuffer = new byte[STREAM_BUFFER_SIZE];
    }

    /**
     * Executes a single CBE (or direct encryption) iteration in two cleanly timed stages.
     */
    public StageExecutionResult executeIteration(
            File inputFile,
            CompressionAlgorithm compression,
            EncryptionAlgorithm encryption
    ) throws IOException, GeneralSecurityException {
        if (!inputFile.exists() || !inputFile.isFile()) {
            throw new IOException("Input dataset file does not exist: " + inputFile.getAbsolutePath());
        }

        long originalSizeBytes = inputFile.length();
        long compressedSizeBytes = originalSizeBytes;
        double compressionWallMs = 0.0;
        double compressionCpuMs = 0.0;

        File tempCompressedFile = new File(cacheDir, TEMP_COMPRESSED_FILENAME);
        if (tempCompressedFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            tempCompressedFile.delete();
        }

        // Generate fresh key, IV/Nonce, and Cipher instance OUTSIDE all timed blocks.
        byte[] keyBytes = new byte[encryption.getKeySizeBits() / 8];
        byte[] ivBytes = new byte[encryption.getIvSizeBytes()];
        secureRandom.nextBytes(keyBytes);
        secureRandom.nextBytes(ivBytes);

        SecretKeySpec secretKey = new SecretKeySpec(keyBytes, encryption.getKeyAlgorithm());
        AlgorithmParameterSpec paramSpec = createParameterSpec(encryption, ivBytes);
        Cipher cipher = encryption.requiresBouncyCastle()
                ? Cipher.getInstance(encryption.getTransformation(), bcProvider)
                : Cipher.getInstance(encryption.getTransformation());
        String providerName = cipher.getProvider() != null ? cipher.getProvider().getName() : "unknown";

        try {
            File stage2InputFile = inputFile;

            // Stage 1: Compression (if not NONE)
            if (compression != CompressionAlgorithm.NONE) {
                long tCompStart = System.nanoTime();
                long cpuCompStart = cpuClock.threadCpuTimeNanos();

                compressFile(inputFile, tempCompressedFile, compression);

                long cpuCompEnd = cpuClock.threadCpuTimeNanos();
                long tCompEnd = System.nanoTime();

                compressionWallMs = (tCompEnd - tCompStart) / 1_000_000.0;
                compressionCpuMs = Math.max(0.0, (cpuCompEnd - cpuCompStart) / 1_000_000.0);
                compressedSizeBytes = tempCompressedFile.length();
                stage2InputFile = tempCompressedFile;
            }

            // Stage 2: Symmetric Encryption -> CountingOutputStream
            CountingOutputStream countingOut = new CountingOutputStream();

            long tEncStart = System.nanoTime();
            long cpuEncStart = cpuClock.threadCpuTimeNanos();

            cipher.init(Cipher.ENCRYPT_MODE, secretKey, paramSpec);
            try (InputStream in = new BufferedInputStream(new FileInputStream(stage2InputFile), STREAM_BUFFER_SIZE);
                 CipherOutputStream cipherOut = new CipherOutputStream(countingOut, cipher)) {
                int bytesRead;
                while ((bytesRead = in.read(ioBuffer)) != -1) {
                    cipherOut.write(ioBuffer, 0, bytesRead);
                }
                cipherOut.flush();
            }

            long cpuEncEnd = cpuClock.threadCpuTimeNanos();
            long tEncEnd = System.nanoTime();

            double encryptionWallMs = (tEncEnd - tEncStart) / 1_000_000.0;
            double encryptionCpuMs = Math.max(0.0, (cpuEncEnd - cpuEncStart) / 1_000_000.0);
            long encryptedSizeBytes = countingOut.getByteCount();

            return new StageExecutionResult(
                    originalSizeBytes,
                    compressedSizeBytes,
                    encryptedSizeBytes,
                    compressionWallMs,
                    compressionCpuMs,
                    encryptionWallMs,
                    encryptionCpuMs,
                    providerName
            );
        } finally {
            if (tempCompressedFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempCompressedFile.delete();
            }
        }
    }

    private void compressFile(File inputFile, File outputFile, CompressionAlgorithm compression) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(inputFile), STREAM_BUFFER_SIZE);
             OutputStream rawOut = new BufferedOutputStream(new FileOutputStream(outputFile), STREAM_BUFFER_SIZE);
             OutputStream compOut = wrapCompressor(rawOut, compression)) {
            int bytesRead;
            while ((bytesRead = in.read(ioBuffer)) != -1) {
                compOut.write(ioBuffer, 0, bytesRead);
            }
            compOut.flush();
        }
    }

    private static OutputStream wrapCompressor(OutputStream out, CompressionAlgorithm compression) throws IOException {
        switch (compression) {
            case DEFLATE:
                return new DeflaterOutputStream(out);
            case GZIP:
                return new GZIPOutputStream(out);
            case BWT:
                return new BZip2CompressorOutputStream(out);
            case NONE:
            default:
                return out;
        }
    }

    private static AlgorithmParameterSpec createParameterSpec(EncryptionAlgorithm encryption, byte[] ivBytes) {
        if (encryption == EncryptionAlgorithm.AES_128_GCM || encryption == EncryptionAlgorithm.AES_256_GCM) {
            return new GCMParameterSpec(encryption.getGcmTagBits(), ivBytes);
        }
        return new IvParameterSpec(ivBytes);
    }

    public static final class StageExecutionResult {
        public final long originalSizeBytes;
        public final long compressedSizeBytes;
        public final long encryptedSizeBytes;
        public final double compressionWallMs;
        public final double compressionCpuMs;
        public final double encryptionWallMs;
        public final double encryptionCpuMs;
        public final String cryptoProvider;

        public StageExecutionResult(
                long originalSizeBytes,
                long compressedSizeBytes,
                long encryptedSizeBytes,
                double compressionWallMs,
                double compressionCpuMs,
                double encryptionWallMs,
                double encryptionCpuMs,
                String cryptoProvider
        ) {
            this.originalSizeBytes = originalSizeBytes;
            this.compressedSizeBytes = compressedSizeBytes;
            this.encryptedSizeBytes = encryptedSizeBytes;
            this.compressionWallMs = compressionWallMs;
            this.compressionCpuMs = compressionCpuMs;
            this.encryptionWallMs = encryptionWallMs;
            this.encryptionCpuMs = encryptionCpuMs;
            this.cryptoProvider = cryptoProvider;
        }

        public double getTotalWallMs() {
            return compressionWallMs + encryptionWallMs;
        }

        public double getTotalCpuMs() {
            return compressionCpuMs + encryptionCpuMs;
        }
    }
}
