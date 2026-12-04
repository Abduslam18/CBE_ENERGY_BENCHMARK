package com.omaralmukhtar.cbebenchmark;

import com.omaralmukhtar.cbebenchmark.data.DatasetGenerator;
import com.omaralmukhtar.cbebenchmark.data.DatasetSize;
import com.omaralmukhtar.cbebenchmark.data.DatasetType;
import com.omaralmukhtar.cbebenchmark.metrics.EnvironmentMonitor;
import com.omaralmukhtar.cbebenchmark.metrics.MetricsCollector;
import com.omaralmukhtar.cbebenchmark.pipeline.BenchmarkPipeline;
import com.omaralmukhtar.cbebenchmark.pipeline.CompressionAlgorithm;
import com.omaralmukhtar.cbebenchmark.pipeline.EncryptionAlgorithm;
import com.omaralmukhtar.cbebenchmark.pipeline.ThreadCpuClock;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BenchmarkPipelineTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void testAll24CbeCombinationsExecuteAndCleanUpTempFile() throws Exception {
        File cacheDir = tempFolder.newFolder("cache");
        File dataDir = tempFolder.newFolder("data");
        File text100k = new File(dataDir, "text_100KB.txt");
        DatasetGenerator.generateSingleFile(text100k, DatasetType.TEXT, DatasetSize.SIZE_100KB,
                new AtomicBoolean(false), null);

        ThreadCpuClock jvmClock = System::nanoTime;

        BenchmarkPipeline pipeline = new BenchmarkPipeline(cacheDir, jvmClock);

        for (CompressionAlgorithm comp : CompressionAlgorithm.values()) {
            for (EncryptionAlgorithm enc : EncryptionAlgorithm.values()) {
                BenchmarkPipeline.StageExecutionResult res = pipeline.executeIteration(text100k, comp, enc);

                assertEquals(DatasetSize.SIZE_100KB.getBytes(), res.originalSizeBytes);
                assertTrue("Encrypted output must be > 0", res.encryptedSizeBytes > 0);
                assertTrue("Encryption wall time must be >= 0", res.encryptionWallMs >= 0.0);

                if (comp == CompressionAlgorithm.NONE) {
                    assertEquals(res.originalSizeBytes, res.compressedSizeBytes);
                    assertEquals(0.0, res.compressionWallMs, 0.0001);
                    assertEquals(0.0, res.compressionCpuMs, 0.0001);
                } else {
                    assertTrue("Text should compress well under " + comp.getId(),
                            res.compressedSizeBytes < res.originalSizeBytes * 0.5);
                }

                if (enc == EncryptionAlgorithm.BLOWFISH_128_CBC) {
                    assertEquals("BC", res.cryptoProvider);
                }

                assertFalse("temp_compressed.bin must be deleted after iteration",
                        new File(cacheDir, "temp_compressed.bin").exists());
            }
        }
    }

    @Test
    public void testMetricsHelperMath() {
        assertEquals(3850, EnvironmentMonitor.normalizeVoltageMv(0));
        assertEquals(4000, EnvironmentMonitor.normalizeVoltageMv(4));
        assertEquals(4120, EnvironmentMonitor.normalizeVoltageMv(4120));
        assertEquals(4120, EnvironmentMonitor.normalizeVoltageMv(4_120_000));

        assertEquals(50.0, MetricsCollector.computeCpuUtilPct(5.0, 10.0), 0.01);
        assertEquals(100.0, MetricsCollector.computeCpuUtilPct(12.0, 10.0), 0.01);
        assertEquals(0.0, MetricsCollector.computeCpuUtilPct(1.0, 0.0), 0.01);
    }
}
