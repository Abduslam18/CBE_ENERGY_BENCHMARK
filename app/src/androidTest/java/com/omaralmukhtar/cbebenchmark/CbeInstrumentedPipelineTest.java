package com.omaralmukhtar.cbebenchmark;

import android.content.Context;
import android.os.Debug;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.omaralmukhtar.cbebenchmark.data.DatasetGenerator;
import com.omaralmukhtar.cbebenchmark.data.DatasetSize;
import com.omaralmukhtar.cbebenchmark.data.DatasetType;
import com.omaralmukhtar.cbebenchmark.pipeline.BenchmarkPipeline;
import com.omaralmukhtar.cbebenchmark.pipeline.CompressionAlgorithm;
import com.omaralmukhtar.cbebenchmark.pipeline.EncryptionAlgorithm;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class CbeInstrumentedPipelineTest {

    @Test
    public void testAllCiphersAndCompressorsOnAndroidRuntime() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File testFile = new File(context.getCacheDir(), "inst_test_100KB.json");
        DatasetGenerator.generateSingleFile(testFile, DatasetType.JSON, DatasetSize.SIZE_100KB,
                new AtomicBoolean(false), null);

        BenchmarkPipeline pipeline = new BenchmarkPipeline(context.getCacheDir(), Debug::threadCpuTimeNanos);
        try {
            for (CompressionAlgorithm comp : CompressionAlgorithm.values()) {
                for (EncryptionAlgorithm enc : EncryptionAlgorithm.values()) {
                    BenchmarkPipeline.StageExecutionResult res = pipeline.executeIteration(testFile, comp, enc);
                    assertEquals(DatasetSize.SIZE_100KB.getBytes(), res.originalSizeBytes);
                    assertTrue(res.encryptedSizeBytes > 0);
                    if (enc == EncryptionAlgorithm.BLOWFISH_128_CBC) {
                        assertEquals("BC", res.cryptoProvider);
                    }
                }
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            testFile.delete();
        }
    }
}
