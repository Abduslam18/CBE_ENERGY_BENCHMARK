package com.omaralmukhtar.cbebenchmark.pipeline;

/**
 * Supported symmetric encryption configurations covering AEAD, CBC, key scaling (RQ3), and Blowfish.
 */
public enum EncryptionAlgorithm {
    AES_128_GCM("AES-128-GCM", "AES/GCM/NoPadding", "AES", 128, 12, 128, false),
    AES_256_GCM("AES-256-GCM", "AES/GCM/NoPadding", "AES", 256, 12, 128, false),
    AES_128_CBC("AES-128-CBC", "AES/CBC/PKCS5Padding", "AES", 128, 16, 0, false),
    AES_256_CBC("AES-256-CBC", "AES/CBC/PKCS5Padding", "AES", 256, 16, 0, false),
    CHACHA20_POLY1305("ChaCha20-Poly1305", "ChaCha20-Poly1305", "ChaCha20", 256, 12, 128, false),
    BLOWFISH_128_CBC("Blowfish-128-CBC", "Blowfish/CBC/PKCS5Padding", "Blowfish", 128, 8, 0, true);

    private final String id;
    private final String transformation;
    private final String keyAlgorithm;
    private final int keySizeBits;
    private final int ivSizeBytes;
    private final int gcmTagBits;
    private final boolean requiresBouncyCastle;

    EncryptionAlgorithm(
            String id,
            String transformation,
            String keyAlgorithm,
            int keySizeBits,
            int ivSizeBytes,
            int gcmTagBits,
            boolean requiresBouncyCastle
    ) {
        this.id = id;
        this.transformation = transformation;
        this.keyAlgorithm = keyAlgorithm;
        this.keySizeBits = keySizeBits;
        this.ivSizeBytes = ivSizeBytes;
        this.gcmTagBits = gcmTagBits;
        this.requiresBouncyCastle = requiresBouncyCastle;
    }

    public String getId() {
        return id;
    }

    public String getTransformation() {
        return transformation;
    }

    public String getKeyAlgorithm() {
        return keyAlgorithm;
    }

    public int getKeySizeBits() {
        return keySizeBits;
    }

    public int getIvSizeBytes() {
        return ivSizeBytes;
    }

    public int getGcmTagBits() {
        return gcmTagBits;
    }

    public boolean requiresBouncyCastle() {
        return requiresBouncyCastle;
    }
}
