package com.sh0sh1n.watavyu.playback;

import com.sh0sh1n.watavyu.conversion.ConversionException;
import com.sh0sh1n.watavyu.conversion.ConversionListener;
import com.sh0sh1n.watavyu.conversion.MediaConverter;
import com.sh0sh1n.watavyu.playback.javafx.JavaFxVideoPlugin;

import java.io.File;

/**
 * One media file on its way to its player, by way of a converted copy if the player cannot play it as it is. Cancelling
 * stops the conversion. A player already opening is left to open, for whoever asked for it to close.
 */
public final class MediaOpening {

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

    /**
     * Returns the file to play: the media file itself, or a copy the player can play, once it is made.
     *
     * @throws ConversionException  if the file cannot be read or converted
     * @throws InterruptedException if the opening is cancelled
     */
    public File playableFile(final File file, final ConversionListener listener)
            throws ConversionException, InterruptedException {
        if (JavaFxVideoPlugin.playsDirectly(file)) {
            return file;
        }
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
