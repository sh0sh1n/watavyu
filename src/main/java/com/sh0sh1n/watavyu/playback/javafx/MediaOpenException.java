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

import javafx.scene.media.MediaException;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

/**
 * A video could not be opened. The message is written for the person who chose the file.
 */
public final class MediaOpenException extends RuntimeException {

    static final String SUPPORTED_FORMAT =
            "Watavyu plays MP4 and QuickTime files (.mp4, .m4v or .mov) with H.264 or HEVC video and AAC audio.";

    MediaOpenException(final String message, final Throwable cause) {
        super(message, cause);
    }

    /** Returns an exception describing why the player rejected the file, from the failure of its opening. */
    static MediaOpenException from(final File file, final ExecutionException failed) {
        Throwable error = failed.getCause();
        if (error instanceof MediaException media) {
            return forMediaError(file.getName(), media.getType(), media.getMessage(), failed);
        }
        return new MediaOpenException("Cannot open " + file.getName() + ": " + error.getMessage(), failed);
    }

    static MediaOpenException forMediaError(final String name, final MediaException.Type type, final String detail,
                                            final Throwable cause) {
        return switch (type) {
            case MEDIA_UNSUPPORTED, UNKNOWN -> unsupported(name, cause);
            case MEDIA_CORRUPTED, MEDIA_INACCESSIBLE, MEDIA_UNAVAILABLE -> new MediaOpenException(
                    "Cannot open " + name + ": the file could not be read (" + detail + ").", cause);
            default -> new MediaOpenException("Cannot open " + name + ": " + detail, cause);
        };
    }

    private static MediaOpenException unsupported(final String name, final Throwable cause) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".mp4") && !lower.endsWith(".m4v") && !lower.endsWith(".mov")) {
            return new MediaOpenException("Cannot open " + name + ": this file type is not supported.\n\n"
                    + SUPPORTED_FORMAT, cause);
        }
        return new MediaOpenException("Cannot open " + name + ": the video or audio codec is not supported.\n\n"
                + SUPPORTED_FORMAT, cause);
    }

    /** Returns an exception for a video in a codec the player opens without showing its picture. */
    static MediaOpenException codecNotShown(final File file, final String code) {
        return new MediaOpenException("Cannot open " + file.getName() + ": its video is in a format Watavyu cannot show ("
                + VideoCodecs.name(code) + ").\n\n" + SUPPORTED_FORMAT, null);
    }

    static MediaOpenException timedOut(final File file, final long seconds, final TimeoutException cause) {
        return new MediaOpenException("Cannot open " + file.getName() + ": the player did not become ready within "
                + seconds + " seconds.", cause);
    }
}
