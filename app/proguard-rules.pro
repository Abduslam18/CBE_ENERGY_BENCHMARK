# Keep BouncyCastle and Apache Commons Compress classes intact if minification is enabled later
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-keep class org.apache.commons.compress.** { *; }
-dontwarn org.apache.commons.compress.**
