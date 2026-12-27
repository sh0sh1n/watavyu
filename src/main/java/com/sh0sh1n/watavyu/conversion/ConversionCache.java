package com.sh0sh1n.watavyu.conversion;

import com.sh0sh1n.watavyu.projectfile.Fingerprint;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * The playable copies of media the player cannot play, in {@code ~/Library/Caches/Watavyu}. A copy is known by its
 * original's path, size and modification time and by how it was made, so a changed file gets a new one. macOS or the
 * user may delete them at any time; they are made again. A copy's modification time is when it was last opened.
 */
public final class ConversionCache {

    /** Names the folder of copies in place of the user's, for tests. */
    static final String DIRECTORY_PROPERTY = "watavyu.cacheDir";

    /** How long a copy stays without being opened (owner, 2026-12-27). */
    static final Duration KEPT = Duration.ofDays(90);

    /** A copy still being made is written to all along; one left this long was abandoned. */
    private static final Duration ABANDONED = Duration.ofDays(1);

    private static final String COPY = ".mp4";
    private static final String UNFINISHED = ".partial";

    private static final Logger logger = LogManager.getLogger(ConversionCache.class);

    private final Path folder;

    ConversionCache(final Path folder) {
        this.folder = folder;
    }

    /** Returns this user's cache. */
    public static ConversionCache ofUser() {
        String directory = System.getProperty(DIRECTORY_PROPERTY);
        return new ConversionCache(directory != null && !directory.isEmpty() ? Path.of(directory)
            : Path.of(System.getProperty("user.home"), "Library", "Caches", "Watavyu"));
    }

    /** Returns where the original's copy is, or will be once it is made. */
    Path copyOf(final File original) {
        return folder.resolve(Fingerprint.of(String.join("\0", original.getAbsolutePath(),
            Long.toString(original.length()), Long.toString(original.lastModified()),
            Integer.toString(Recipe.VERSION))) + COPY);
    }

    /** Returns the original's copy, marked as used now, or null if it has none. */
    File find(final File original) {
        Path copy = copyOf(original);
        if (!Files.isRegularFile(copy)) {
            return null;
        }
        try {
            Files.setLastModifiedTime(copy, FileTime.from(Instant.now()));
        } catch (IOException e) {
            logger.warn("Cannot mark " + copy + " as used", e);
        }
        return copy.toFile();
    }

    /** Returns a file to write a copy to, which {@link #finish} makes the copy. */
    Path begin(final File original) throws IOException {
        Files.createDirectories(folder);
        return folder.resolve(copyOf(original).getFileName() + "." + UUID.randomUUID() + UNFINISHED);
    }

    /** Makes a finished file the original's copy, in one step, so no one opens half of one. */
    File finish(final Path unfinished, final Path copy) throws IOException {
        return Files.move(unfinished, copy, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            .toFile();
    }

    /** Returns how many bytes can still be written to the cache's volume. */
    long room() {
        return folder.toFile().getUsableSpace();
    }

    /** Deletes the copies not opened for 90 days, and what conversions cut short left behind, in the background. */
    public void removeUnusedInBackground() {
        Thread.ofVirtual().name("clear-conversion-cache").start(() -> removeUnused(Instant.now()));
    }

    void removeUnused(final Instant now) {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*{" + COPY + "," + UNFINISHED + "}")) {
            for (Path file : files) {
                Duration kept = file.toString().endsWith(UNFINISHED) ? ABANDONED : KEPT;
                if (Files.getLastModifiedTime(file).toInstant().isBefore(now.minus(kept))) {
                    logger.info("Delete the unused copy " + file);
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException e) {
            logger.warn("Cannot clear unused copies from " + folder, e);
        }
    }
}
