package com.sh0sh1n.watavyu.playback.javafx;

import com.sh0sh1n.watavyu.conversion.ConversionCache;
import com.sh0sh1n.watavyu.conversion.MediaConverter;
import com.sh0sh1n.watavyu.models.Identifier;
import com.sh0sh1n.watavyu.playback.StreamViewer;
import com.sh0sh1n.watavyu.util.ClockTimer;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.awt.Dimension;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/**
 * Which containers and codecs show their picture in the real player ({@link VideoCodecs}). Needs what
 * {@link PlaybackIntegrationTest} does: ffmpeg, here with libsvtav1 and libvpx, and an awake display.
 */
public class VideoCodecIntegrationTest {

    private static final int FPS = 30;
    private static final long SEEK_TIMEOUT_MILLIS = 3_000;

    private File folder;
    private File source;

    @BeforeClass
    public void createSource() throws Exception {
        folder = new File(System.getProperty("fixtureDir", "build/playback-fixtures"), "codecs");
        folder.mkdirs();
        source = new File(folder, "source.mp4");
        if (!source.isFile()) {
            String barcode = "color=c=black:s=1024x64:r=" + FPS
                    + ",format=gray,geq=lum='if(bitand(N\\,pow(2\\,floor(X/64)))\\,255\\,0)'";
            PlaybackIntegrationTest.run(PlaybackIntegrationTest.findFfmpeg(), "-v", "error", "-y",
                    "-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=" + FPS, "-f", "lavfi", "-i", barcode,
                    "-filter_complex", "[1:v]format=yuv420p[bar];[0:v][bar]overlay=0:0:shortest=1[v]",
                    "-map", "[v]", "-t", "3", "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p",
                    "-g", Integer.toString(FPS), source.getPath());
        }
        JavaFxToolkit.ensureStarted();
    }

    /** Returns the source in another container or codec, made by ffmpeg on the first run. */
    private File encoded(final String name, final String... options) throws Exception {
        File file = new File(folder, name);
        if (!file.isFile()) {
            List<String> command = new ArrayList<>(List.of(PlaybackIntegrationTest.findFfmpeg(), "-v", "error", "-y",
                    "-i", source.getPath()));
            command.addAll(List.of(options));
            command.add(file.getPath());
            PlaybackIntegrationTest.run(command.toArray(new String[0]));
        }
        return file;
    }

    @DataProvider
    public Object[][] shown() {
        return new Object[][]{
            {"avc1", "h264.mov", new String[]{"-c", "copy"}},
            {"hvc1", "hevc.mp4", new String[]{"-c:v", "hevc_videotoolbox", "-q:v", "65", "-tag:v", "hvc1"}},
            {"hvc1", "hevc.mov", new String[]{"-c:v", "hevc_videotoolbox", "-q:v", "65", "-tag:v", "hvc1"}},
            {"hvc1", "hevc-10-bit.mp4", new String[]{"-c:v", "hevc_videotoolbox", "-q:v", "65", "-profile:v", "main10",
                "-pix_fmt", "p010le", "-tag:v", "hvc1"}},
            {"mp4v", "mpeg4.mp4", new String[]{"-c:v", "mpeg4", "-q:v", "3"}},
            {"mp4v", "mpeg2.mp4", new String[]{"-c:v", "mpeg2video", "-q:v", "3"}},
            {"jpeg", "mjpeg.mov", new String[]{"-c:v", "mjpeg", "-q:v", "3"}},
        };
    }

    @Test(dataProvider = "shown")
    public void showsTheExactFrame(final String code, final String name, final String[] options) throws Exception {
        File file = encoded(name, options);
        assertEquals(Mp4FrameTable.readVideoCodec(file), code);
        assertTrue(VideoCodecs.isShown(code));

        assertTrue(JavaFxVideoPlugin.playsDirectly(file));
        assertShowsFrames(file);
    }

    private static void assertShowsFrames(final File file) throws Exception {
        FxPlaybackEngine engine = FxPlaybackEngine.open(file, 30);
        try {
            FrameIndex frames = Mp4FrameTable.read(file);
            JavaFxPlayback playback = new JavaFxPlayback(engine, frames, Platform::runLater);
            FrameProbe probe = FrameProbe.attach(engine.player());
            for (int frame : new int[]{70, 11, 44}) {
                long start = System.nanoTime();
                playback.seek(frames.reportedMillis(frame));
                assertTrue(probe.awaitFrame(frame, start, SEEK_TIMEOUT_MILLIS) >= 0,
                        file.getName() + " shows " + probe.read() + ", not frame " + frame);
            }
        } finally {
            dispose(engine);
        }
    }

    @DataProvider
    public Object[][] notShown() {
        return new Object[][]{
            {"AV1", "av1.mp4", new String[]{"-c:v", "libsvtav1", "-preset", "8", "-crf", "15"}},
            {"VP9", "vp9.mp4", new String[]{"-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "8"}},
            {"avc3", "avc3.mp4", new String[]{"-c", "copy", "-tag:v", "avc3"}},
            {"hev1", "hev1.mp4", new String[]{"-c:v", "hevc_videotoolbox", "-q:v", "65", "-tag:v", "hev1"}},
            {"ProRes", "prores.mov", new String[]{"-c:v", "prores_videotoolbox"}},
            {"ProRes", "prores-hq.mov", new String[]{"-c:v", "prores_videotoolbox", "-profile:v", "hq"}},
            {"ProRes", "prores-4444.mov", new String[]{"-c:v", "prores_videotoolbox", "-profile:v", "4444"}},
        };
    }

    /** Opened regardless, none of the refused codecs shows its frames: the refusals are still needed. */
    @Test(dataProvider = "notShown")
    public void thePlayerShowsNoPictureForARefusedCodec(final String codec, final String name, final String[] options)
            throws Exception {
        File file = encoded(name, options);
        FxPlaybackEngine engine = FxPlaybackEngine.open(file, 30);
        try {
            FrameIndex frames = Mp4FrameTable.read(file);
            new JavaFxPlayback(engine, frames, Platform::runLater).seek(frames.reportedMillis(70));
            assertEquals(FrameProbe.attach(engine.player()).awaitFrame(70, System.nanoTime(), 1_500), -1L,
                    codec + " shows now, so it need not be refused");
        } finally {
            dispose(engine);
        }
    }

    /** A phone held upright stores its frames on their side, with a turn for the player to make. */
    @Test
    public void aTurnedVideoStandsUpright() throws Exception {
        // White on the left and black on the right as stored; ffmpeg counts turns counterclockwise.
        File stored = encoded("halves.mp4", "-vf", "drawbox=c=black:t=fill,drawbox=w=iw/2:c=white:t=fill",
                "-c:v", "libx264", "-pix_fmt", "yuv420p");
        File turned = new File(folder, "halves-turned.mov");
        if (!turned.isFile()) {
            PlaybackIntegrationTest.run(PlaybackIntegrationTest.findFfmpeg(), "-v", "error", "-y",
                    "-display_rotation:v:0", "-90", "-i", stored.getPath(), "-c", "copy", turned.getPath());
        }
        assertEquals(Mp4FrameTable.readQuarterTurns(stored), 0);
        assertEquals(Mp4FrameTable.readQuarterTurns(turned), 1);

        StreamViewer viewer = JavaFxVideoPlugin.open(Identifier.generateIdentifier(), turned, turned, null,
                mock(ClockTimer.class), false);
        assertEquals(viewer.getVideoSize(), new Dimension(720, 1280));
        JavaFxToolkit.onEdtAndWait(() -> {
            viewer.close();
            return null;
        });

        FxPlaybackEngine engine = FxPlaybackEngine.open(turned, 30);
        try {
            Scene scene = JavaFxToolkit.onFx(() ->
                    new Scene(JavaFxVideoViewer.picture(engine.player(), 1), 180, 320)).get();
            assertTrue(showsWhiteAboveBlack(scene), "turned clockwise, the left of the picture is its top");
        } finally {
            dispose(engine);
        }
    }

    /** Waits for the picture to fill the scene to its corners, white in the top half and black in the bottom. */
    private static boolean showsWhiteAboveBlack(final Scene scene) throws Exception {
        long deadline = System.nanoTime() + SEEK_TIMEOUT_MILLIS * 1_000_000;
        while (System.nanoTime() < deadline) {
            boolean shown = JavaFxToolkit.onFx(() -> {
                PixelReader pixels = scene.snapshot(null).getPixelReader();
                return pixels.getColor(5, 5).getBrightness() > 0.9 && pixels.getColor(174, 150).getBrightness() > 0.9
                        && pixels.getColor(5, 170).getBrightness() < 0.1;
            }).get();
            if (shown) {
                return true;
            }
        }
        return false;
    }

    private static void dispose(final FxPlaybackEngine engine) throws Exception {
        JavaFxToolkit.onFx(() -> {
            engine.dispose();
            return null;
        }).get();
    }


    /** A codec that would show nothing plays from its converted copy, frame for frame. */
    @Test(dataProvider = "notShown")
    public void theConvertedCopyShowsTheExactFrame(final String codec, final String name, final String[] options)
            throws Exception {
        File file = encoded(name, options);
        assertFalse(JavaFxVideoPlugin.playsDirectly(file), codec);

        File copy = new MediaConverter(ConversionCache.ofUser()).playableCopy(file, percent -> { });

        assertTrue(JavaFxVideoPlugin.playsDirectly(copy));
        assertShowsFrames(copy);
    }

    @Test
    public void aMovOpensInAVideoWindow() throws Exception {
        File file = encoded("h264.mov", "-c", "copy");
        StreamViewer viewer = JavaFxVideoPlugin.open(Identifier.generateIdentifier(), file, file, null,
                mock(ClockTimer.class), false);
        try {
            assertEquals(viewer.getDuration(), 3_000L);
        } finally {
            JavaFxToolkit.onEdtAndWait(() -> {
                viewer.close();
                return null;
            });
        }
    }
}
