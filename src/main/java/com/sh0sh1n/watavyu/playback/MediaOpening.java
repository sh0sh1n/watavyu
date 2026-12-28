package com.sh0sh1n.watavyu.playback;

import com.sh0sh1n.watavyu.conversion.ConversionException;
import com.sh0sh1n.watavyu.conversion.ConversionListener;
import com.sh0sh1n.watavyu.conversion.MediaConverter;
import com.sh0sh1n.watavyu.playback.javafx.JavaFxVideoPlugin;
import com.sh0sh1n.watavyu.playback.javafx.MediaOpenException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;

/**
 * One media file on its way to its player, by way of a converted copy if the player cannot play it as it is. Cancelling
 * stops the conversion. A player already opening is left to open, for whoever asked for it to close.
 */
public final class MediaOpening {

    private static final Logger logger = LogManager.getLogger(MediaOpening.class);

    private final MediaConverter converter;

    /** Guards what follows. */
    private final Object lock = new Object();

    /** The thread converting, or null. */
    private Thread converting;

    private boolean cancelled;

    /** An opening that makes its copy, if it needs one, with that converter. */
    public MediaOpening(final MediaConverter converter) {
        this.converter = converter;
    }

    /** Opens a player. */
    @FunctionalInterface
    public interface Player {

        /**
         * Opens a player on a file.
         *
         * @param playable the media file itself, or its converted copy
         */
        StreamViewer open(File playable);
    }

    /**
     * Opens the file as it is, or if the player does not play it so, by a copy it can play, once that is made. Blocks
     * until then.
     *
     * @throws ConversionException  if the file cannot be read or converted
     * @throws MediaOpenException   if the player cannot open it
     * @throws InterruptedException if the opening is cancelled
     */
    public StreamViewer open(final File file, final Player player, final ConversionListener listener)
            throws ConversionException, InterruptedException {
        if (JavaFxVideoPlugin.playsDirectly(file)) {
            try {
                return player.open(file);
            } catch (MediaOpenException e) {
                if (!e.isUnsupported()) {
                    throw e;
                }
                logger.info("The player does not play " + file + " as it is", e);
            }
        }
        File copy = convert(file, listener);
        try {
            return player.open(copy);
        } catch (MediaOpenException e) {
            // Made again next time, in case it is the copy that is damaged.
            converter.discard(file);
            throw e;
        }
    }

    private File convert(final File file, final ConversionListener listener)
            throws ConversionException, InterruptedException {
        synchronized (lock) {
            if (cancelled) {
                throw new InterruptedException("Cancelled before converting " + file);
            }
            converting = Thread.currentThread();
        }
        try {
            return converter.playableCopy(file, listener);
        } finally {
            synchronized (lock) {
                converting = null;
                // Cancelled just as it was done: what comes after is not to be interrupted.
                Thread.interrupted();
            }
        }
    }

    /** Stops the conversion, if there is one. */
    public void cancel() {
        synchronized (lock) {
            cancelled = true;
            if (converting != null) {
                converting.interrupt();
            }
        }
    }

    public boolean isCancelled() {
        synchronized (lock) {
            return cancelled;
        }
    }
}
