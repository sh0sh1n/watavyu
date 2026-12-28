package com.sh0sh1n.watavyu.conversion;

/** Told how the conversion of a media file goes, on whichever thread it runs. */
@FunctionalInterface
public interface ConversionListener {

    /**
     * How much is converted. It is told of 0 first, and may wait there while other files have their turn.
     *
     * @param percent from 0 to 100
     */
    void progressed(int percent);

    /**
     * How long the media is, as far as its file says before it is converted.
     *
     * @param durationMillis its length in milliseconds, more than 0
     */
    default void inspected(final long durationMillis) {
    }
}
