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

import javafx.application.Platform;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.sh0sh1n.watavyu.models.Identifier;
import com.sh0sh1n.watavyu.util.ClockTimer;
import com.sh0sh1n.watavyu.playback.StreamViewer;

import javax.swing.filechooser.FileFilter;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Frame;
import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.List;
import java.util.stream.Stream;
import java.util.concurrent.ExecutionException;

/**
 * Video playback through OpenJFX Media, the only video player. It plays MP4 and QuickTime video in the codecs it shows
 * ({@link VideoCodecs}), and audio; other media plays from a converted copy ({@link #playsDirectly}).
 */
public final class JavaFxVideoPlugin {

    private static final Logger logger = LogManager.getLogger(JavaFxVideoPlugin.class);

    /** Containers whose video plays as it is, if its codec does. */
    private static final List<String> VIDEO_EXTENSIONS = List.of("mp4", "m4v", "mov");

    /** Audio that OpenJFX plays on macOS. */
    private static final List<String> AUDIO_EXTENSIONS = List.of("m4a", "mp3", "wav", "aif", "aiff");

    /** Media that plays from a converted copy. */
    private static final List<String> CONVERTED_EXTENSIONS = List.of(
            "mkv", "webm", "avi", "divx", "wmv", "asf", "flv", "f4v", "mpg", "mpeg", "vob", "mod", "tod", "ts", "mts",
            "m2ts", "m2t", "mxf", "dv", "3gp", "3g2", "ogv",
            "ogg", "oga", "opus", "flac", "wma", "aac", "amr", "caf", "ac3", "mka");

    /** The extensions of the media files Watavyu opens. */
    public static final List<String> MEDIA_EXTENSIONS =
            Stream.of(VIDEO_EXTENSIONS, AUDIO_EXTENSIONS, CONVERTED_EXTENSIONS).flatMap(List::stream).toList();

    /** The media files Watavyu opens, for file choosers. */
    public static final FileFilter VIDEO_FILE_FILTER =
            new FileNameExtensionFilter("Media files", MEDIA_EXTENSIONS.toArray(new String[0]));

    /** Frame rate assumed when a file's frame times cannot be read. */
    private static final double FALLBACK_FRAMES_PER_SECOND = 30;

    private static final long OPEN_TIMEOUT_SECONDS = 30;

    private JavaFxVideoPlugin() {
    }

    /**
     * Opens the file and builds its window. Blocks until the media is ready, so callers
     * must use a background thread; the window itself is built on the Swing EDT.
     *
     * @param sourceFile   the media file, as the user knows it
     * @param playableFile what to play: the file itself, or its converted copy
     * @param clockTimer   the clock the player follows
     * @throws MediaOpenException With a user-facing message if the file cannot be played.
     */
    public static StreamViewer open(final Identifier identifier, final File sourceFile, final File playableFile,
                                    final Frame parent, final ClockTimer clockTimer, final boolean modal) {
        FxPlaybackEngine engine = FxPlaybackEngine.open(sourceFile, playableFile, OPEN_TIMEOUT_SECONDS);
        boolean opened = false;
        try {
            // Audio has no frames: positions keep to an assumed rate, and frame stepping is off.
            FrameIndex frames = engine.width() > 0
                    ? readFrames(playableFile, engine.durationMillis())
                    : FrameIndex.assumed(FALLBACK_FRAMES_PER_SECOND, engine.durationMillis());
            int quarterTurns = engine.width() > 0 ? readQuarterTurns(playableFile) : 0;
            StreamViewer viewer = JavaFxToolkit.onEdtAndWait(
                    () -> new JavaFxVideoViewer(identifier, sourceFile, parent, clockTimer, modal, engine, frames,
                            quarterTurns));
            opened = true;
            return viewer;
        } catch (ExecutionException e) {
            throw new MediaOpenException("Cannot open " + sourceFile.getName() + ": " + e.getCause().getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MediaOpenException("Interrupted while opening " + sourceFile.getName(), e);
        } finally {
            if (!opened) {
                // Whatever stopped the window, the player it would have shown goes.
                Platform.runLater(engine::dispose);
            }
        }
    }

    /**
     * Returns whether it is media Watavyu opens, judged by its name in any letter case.
     * @param file a file
     */
    public static boolean isMediaFile(final File file) {
        return MEDIA_EXTENSIONS.contains(extension(file));
    }

    /** Returns the file's extension in lower case, empty if it has none. */
    private static String extension(final File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1) : "";
    }

    /**
     * Returns whether the player plays the file as it is. Other media needs a converted copy
     * ({@link com.sh0sh1n.watavyu.conversion.MediaConverter}): another container, a codec that would open and show no
     * picture, or a fragmented MP4, whose frames the player could not step through.
     */
    public static boolean playsDirectly(final File file) {
        String extension = extension(file);
        if (AUDIO_EXTENSIONS.contains(extension)) {
            return true;
        }
        if (!VIDEO_EXTENSIONS.contains(extension)) {
            return false;
        }
        try {
            String codec = Mp4FrameTable.readVideoCodec(file);
            if (codec == null) {
                return true;
            }
            if (!VideoCodecs.isShown(codec)) {
                return false;
            }
            Mp4FrameTable.read(file);
            return true;
        } catch (IOException e) {
            logger.info("Not to be played as it is: " + file, e);
            return false;
        } catch (RuntimeException e) {
            // Frame times that make no sense: it plays, without stepping (readFrames).
            logger.warn("Cannot read the frames of " + file, e);
            return true;
        }
    }

    private static int readQuarterTurns(final File file) {
        try {
            return Mp4FrameTable.readQuarterTurns(file);
        } catch (IOException | RuntimeException e) {
            logger.warn("Cannot read which way up " + file + " is; showing it as stored", e);
            return 0;
        }
    }

    static FrameIndex readFrames(final File file, final double durationMillis) {
        try {
            return Mp4FrameTable.read(file);
        } catch (IOException | RuntimeException e) {
            logger.warn("Cannot read frame times from " + file + "; assuming " + FALLBACK_FRAMES_PER_SECOND
                    + " fps and disabling frame stepping", e);
            return FrameIndex.assumed(FALLBACK_FRAMES_PER_SECOND, durationMillis);
        }
    }
}
