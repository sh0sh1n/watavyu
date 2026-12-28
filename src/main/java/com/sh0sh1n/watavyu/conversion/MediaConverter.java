package com.sh0sh1n.watavyu.conversion;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Semaphore;

/**
 * Makes media the player cannot play into copies it can, each made once and kept in the {@link ConversionCache}. The
 * original is only read. One copy is made at a time, as one conversion already uses all of the video hardware.
 */
public final class MediaConverter {

    /** How much shorter than its original a copy may be, in milliseconds, when ffmpeg met an error. */
    private static final long SHORTFALL_MILLIS = 1_000;

    /** Room left on the disk for everything else. */
    private static final long RESERVE_BYTES = 500_000_000;

    private static final Logger logger = LogManager.getLogger(MediaConverter.class);

    /** Held while a copy is made, by whichever converter makes it. Those waiting go in order. */
    private static final Semaphore TURN = new Semaphore(1, true);

    private final ConversionCache cache;

    /** Makes a converter that keeps its copies in that cache. */
    public MediaConverter(final ConversionCache cache) {
        this.cache = cache;
    }

    /**
     * Returns a playable copy of a media file, making it if there is none. Blocks for as long as that takes, minutes
     * for a long recording; interrupting the thread stops it and leaves nothing behind.
     *
     * @param original the media file
     * @param listener told how it goes, if a copy has to be made
     * @throws ConversionException if the file cannot be read or converted
     */
    public File playableCopy(final File original, final ConversionListener listener)
            throws ConversionException, InterruptedException {
        File made = cache.find(original);
        if (made != null) {
            return made;
        }
        MediaInfo info = Ffmpeg.inspect(original);
        if (info.video() == null && info.audio().isEmpty()) {
            throw new ConversionException(original, "it has no video or sound.");
        }
        if (info.durationMillis() > 0) {
            listener.inspected(info.durationMillis());
        }
        listener.progressed(0);
        TURN.acquire();
        try {
            // Another clip of the same file may have had its turn first.
            made = cache.find(original);
            return made != null ? made : make(original, info, listener);
        } catch (IOException e) {
            throw new ConversionException(original, "its converted copy could not be written (" + e.getMessage() + ").",
                e);
        } finally {
            TURN.release();
        }
    }

    /**
     * Deletes the copy of a media file, as one the player could not open, so it is made again next time.
     */
    public void discard(final File original) {
        try {
            Files.deleteIfExists(cache.copyOf(original));
        } catch (IOException e) {
            logger.warn("Cannot delete the copy of " + original, e);
        }
    }

    /**
     * Refuses a copy that ends before its original does. After a read error, as when a network volume goes away,
     * ffmpeg finishes the copy with what it has and calls it done.
     */
    private static void requireWhole(final File original, final MediaInfo info, final Path copy)
            throws ConversionException, InterruptedException {
        long copied = Ffmpeg.inspect(copy.toFile()).durationMillis();
        if (copied < info.durationMillis() - SHORTFALL_MILLIS) {
            throw new ConversionException(original, "only the first " + copied / 1000 + " of its "
                + info.durationMillis() / 1000 + " seconds could be read. It may be damaged, or its disk may have "
                + "been disconnected.");
        }
    }

    private File make(final File original, final MediaInfo info, final ConversionListener listener)
            throws IOException, ConversionException, InterruptedException {
        // Named before it is read, so a file changed meanwhile does not pass for the one converted.
        Path copy = cache.copyOf(original);
        Path unfinished = cache.begin(original);
        long needed = Recipe.roomNeeded(info, original.length()) + RESERVE_BYTES;
        if (cache.room() < needed) {
            throw new ConversionException(original, "converting it needs about " + (needed / 1_000_000_000 + 1)
                + " GB free on this Mac's disk.");
        }
        try {
            long start = System.nanoTime();
            boolean clean = Ffmpeg.convert(original, Recipe.options(info), unfinished, millis -> {
                if (info.durationMillis() > 0) {
                    listener.progressed((int) Math.max(0, Math.min(100, millis * 100 / info.durationMillis())));
                }
            });
            if (!clean) {
                requireWhole(original, info, unfinished);
            }
            logger.info("Converted " + original + " in " + (System.nanoTime() - start) / 1_000_000 + " ms to " + copy);
            return cache.finish(unfinished, copy);
        } finally {
            Files.deleteIfExists(unfinished);
        }
    }
}
