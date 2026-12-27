package com.sh0sh1n.watavyu.conversion;

import org.testng.annotations.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class ConversionCacheTest {

    @Test
    public void copiesUnusedFor90DaysAreDeleted() throws Exception {
        Path folder = Files.createTempDirectory("conversion-cache");
        ConversionCache cache = new ConversionCache(folder);
        Instant now = Instant.now();
        Path used = aged(folder.resolve("used.mp4"), now, Duration.ofDays(89));
        Path unused = aged(folder.resolve("unused.mp4"), now, Duration.ofDays(91));
        Path making = aged(folder.resolve("a.mp4.1.partial"), now, Duration.ofHours(1));
        Path abandoned = aged(folder.resolve("b.mp4.2.partial"), now, Duration.ofDays(2));
        Path other = aged(folder.resolve("notes.txt"), now, Duration.ofDays(400));

        cache.removeUnused(now);

        assertTrue(Files.exists(used));
        assertFalse(Files.exists(unused));
        assertTrue(Files.exists(making));
        assertFalse(Files.exists(abandoned));
        assertTrue(Files.exists(other), "not a copy");
        for (Path file : new Path[]{used, making, other, folder}) {
            Files.delete(file);
        }
        cache.removeUnused(now);
    }

    @Test
    public void openingACopyMarksItUsed() throws Exception {
        Path folder = Files.createTempDirectory("conversion-cache");
        ConversionCache cache = new ConversionCache(folder);
        File original = new File("/study/cam.avi");
        assertNull(cache.find(original));

        Path copy = aged(cache.copyOf(original), Instant.now(), Duration.ofDays(80));
        assertEquals(cache.find(original), copy.toFile());
        assertTrue(Files.getLastModifiedTime(copy).toInstant().isAfter(Instant.now().minusSeconds(60)));
        Files.delete(copy);
        Files.delete(folder);
    }

    private static Path aged(final Path file, final Instant now, final Duration age) throws Exception {
        Files.writeString(file, "");
        return Files.setLastModifiedTime(file, FileTime.from(now.minus(age)));
    }
}
