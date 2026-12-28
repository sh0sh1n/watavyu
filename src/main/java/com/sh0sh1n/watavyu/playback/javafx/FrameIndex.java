/*
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.sh0sh1n.watavyu.playback.javafx;

import java.util.Arrays;

/**
 * Presentation times of every video frame in a stream, in milliseconds.
 *
 * Watavyu works in whole milliseconds while frames start at fractional times
 * (frame 1 of 30 fps video starts at 33.33 ms). {@link #reportedMillis(int)} rounds
 * a frame start up so that {@link #frameAt(long)} maps the reported time back to the
 * same frame. Seeks aim at {@link #seekTargetMillis(int)}, the middle of the frame, so
 * that rounding inside the decoder cannot land on the previous frame.
 */
public final class FrameIndex {

    /** Frame durations within this tolerance are treated as one constant rate. */
    private static final double CONSTANT_RATE_TOLERANCE_MILLIS = 1.0;

    /** Streams with more frames than this ignore edge frames when judging a constant rate. */
    private static final int EDGE_FRAMES = 10;

    private final double[] frameStarts;
    private final double lastFrameEnd;
    private final boolean timesMeasured;

    private FrameIndex(final double[] startMillis, final double endMillis, final boolean measured) {
        if (startMillis.length == 0) {
            throw new IllegalArgumentException("A frame index needs at least one frame");
        }
        for (int i = 1; i < startMillis.length; i++) {
            if (startMillis[i] <= startMillis[i - 1]) {
                throw new IllegalArgumentException("Frame times must be strictly increasing at frame " + i);
            }
        }
        if (endMillis <= startMillis[startMillis.length - 1]) {
            throw new IllegalArgumentException("The stream must end after its last frame starts");
        }
        this.frameStarts = startMillis;
        this.lastFrameEnd = endMillis;
        this.timesMeasured = measured;
    }

    /**
     * Returns an index of frames whose times were measured from the file.
     *
     * @param startMillis Presentation start of each frame, strictly increasing.
     * @param endMillis End of the last frame.
     */
    public static FrameIndex measured(final double[] startMillis, final double endMillis) {
        return new FrameIndex(startMillis.clone(), endMillis, true);
    }

    /**
     * An index for a stream whose frame times could not be read. Frames are assumed to
     * be evenly spaced, so stepping by frame is not trustworthy; see {@link #isMeasured()}.
     */
    public static FrameIndex assumed(final double framesPerSecond, final double durationMillis) {
        double frameMillis = 1000.0 / framesPerSecond;
        // The tolerance keeps a duration that is an exact multiple of frames from gaining a frame.
        int count = Math.max(1, (int) Math.ceil(durationMillis / frameMillis - 1e-9));
        double[] starts = new double[count];
        for (int i = 0; i < count; i++) {
            starts[i] = i * frameMillis;
        }
        return new FrameIndex(starts, Math.max(durationMillis, starts[count - 1] + frameMillis), false);
    }

    /** Returns true when frame times were read from the file rather than assumed. */
    public boolean isMeasured() {
        return timesMeasured;
    }

    public int frameCount() {
        return frameStarts.length;
    }

    /** Returns end of the last frame, which is the stream duration. */
    public double endMillis() {
        return lastFrameEnd;
    }

    /**
     * Returns the nominal frame rate. Of a constant rate it is the average, as each frame's time may be rounded to a
     * millisecond (MKV and WebM store no finer), taken as the whole or NTSC rate (30 or 29.97) it is within that
     * rounding of. Otherwise it is the inverse of the median frame duration.
     */
    public double framesPerSecond() {
        // The edge frames isConstantRate leaves out.
        int from = frameStarts.length > EDGE_FRAMES ? 1 : 0;
        int to = frameStarts.length > EDGE_FRAMES ? frameStarts.length - 2 : frameStarts.length - 1;
        if (to > from && isConstantRate()) {
            double span = frameStarts[to] - frameStarts[from];
            double average = (to - from) * 1000.0 / span;
            double whole = Math.rint(average);
            double ntsc = whole * 1000 / 1001;
            double usual = Math.abs(average - whole) <= Math.abs(average - ntsc) ? whole : ntsc;
            return Math.abs(average - usual) <= average * CONSTANT_RATE_TOLERANCE_MILLIS / span ? usual : average;
        }
        double[] durations = new double[frameStarts.length];
        for (int i = 0; i < durations.length; i++) {
            durations[i] = frameDurationMillis(i);
        }
        Arrays.sort(durations);
        int middle = durations.length / 2;
        double median = durations.length % 2 == 1 ? durations[middle] : (durations[middle - 1] + durations[middle]) / 2;
        return 1000.0 / median;
    }

    /**
     * Returns true when every frame lasts the same time, within a millisecond. Encoders often
     * leave an odd duration on the first frame or the last two (OBS recordings hold the
     * second-to-last frame for two frame times), so those are ignored when there are enough frames.
     */
    public boolean isConstantRate() {
        int from = frameStarts.length > EDGE_FRAMES ? 1 : 0;
        int to = frameStarts.length > EDGE_FRAMES ? frameStarts.length - 2 : frameStarts.length;
        double min = Double.MAX_VALUE;
        double max = 0;
        for (int i = from; i < to; i++) {
            double duration = frameDurationMillis(i);
            min = Math.min(min, duration);
            max = Math.max(max, duration);
        }
        return max - min <= CONSTANT_RATE_TOLERANCE_MILLIS;
    }

    /**
     * Returns the frame on screen at that time, clamped to the first and last frame.
     * @param millis A stream time.
     */
    public int frameAt(final double millis) {
        int i = Arrays.binarySearch(frameStarts, millis);
        int frame = i >= 0 ? i : -i - 2;
        return Math.max(0, Math.min(frame, frameStarts.length - 1));
    }

    public double startMillis(final int frame) {
        return frameStarts[frame];
    }

    /** Returns the frame start rounded up to a whole millisecond, which still maps back to this frame. */
    public long reportedMillis(final int frame) {
        return (long) Math.ceil(frameStarts[frame]);
    }

    /** Returns the middle of the frame, where an exact seek reliably shows this frame. */
    public double seekTargetMillis(final int frame) {
        return frameStarts[frame] + frameDurationMillis(frame) / 2;
    }

    private double frameDurationMillis(final int frame) {
        double next = frame + 1 < frameStarts.length ? frameStarts[frame + 1] : lastFrameEnd;
        return next - frameStarts[frame];
    }
}
