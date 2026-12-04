package com.omaralmukhtar.cbebenchmark;

import com.omaralmukhtar.cbebenchmark.data.DatasetGenerator;
import com.omaralmukhtar.cbebenchmark.data.DatasetSize;
import com.omaralmukhtar.cbebenchmark.data.DatasetType;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DatasetGeneratorTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void testExactSizesAndHeadersFor100KbAnd1Mb() throws Exception {
        File dir = tempFolder.newFolder("datasets");
        AtomicBoolean cancel = new AtomicBoolean(false);

        for (DatasetType type : DatasetType.values()) {
            for (DatasetSize size : new DatasetSize[]{DatasetSize.SIZE_100KB, DatasetSize.SIZE_1MB}) {
                File out = new File(dir, DatasetGenerator.getCanonicalFileName(type, size));
                DatasetGenerator.generateSingleFile(out, type, size, cancel, null);
                assertTrue("File should exist: " + out.getName(), out.exists());
                assertEquals("Exact byte count for " + out.getName(), size.getBytes(), out.length());
            }
        }

        // Verify BMP 24-bit header
        File bmp100k = new File(dir, DatasetGenerator.getCanonicalFileName(DatasetType.IMAGE_BMP, DatasetSize.SIZE_100KB));
        byte[] bmpBytes = Files.readAllBytes(bmp100k.toPath());
        assertEquals('B', bmpBytes[0]);
        assertEquals('M', bmpBytes[1]);
        ByteBuffer bb = ByteBuffer.wrap(bmpBytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals((int) DatasetSize.SIZE_100KB.getBytes(), bb.getInt(2));
        assertEquals(54, bb.getInt(10));
        assertEquals(24, bb.getShort(28));
        assertEquals(0, bb.getInt(30)); // BI_RGB

        // Verify JSON structure
        File json100k = new File(dir, DatasetGenerator.getCanonicalFileName(DatasetType.JSON, DatasetSize.SIZE_100KB));
        String jsonStr = new String(Files.readAllBytes(json100k.toPath()), StandardCharsets.UTF_8).trim();
        assertTrue(jsonStr.startsWith("["));
        assertTrue(jsonStr.endsWith("]"));
    }
}
