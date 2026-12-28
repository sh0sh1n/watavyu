package com.sh0sh1n.watavyu.conversion;

import com.sh0sh1n.watavyu.playback.javafx.FrameIndex;
import com.sh0sh1n.watavyu.playback.javafx.Mp4FrameTable;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * Copies made by the ffmpeg the app carries, of small files made by tools/playback/make-unit-fixtures.sh. Annotations
 * are timed against the original, so what matters most is that every frame of a copy keeps its time.
 */
public class MediaConverterTest {

    private Path folder;
    private Path cacheFolder;
    private MediaConverter converter;

    @BeforeMethod
    public void setUp() throws Exception {
        folder = Files.createTempDirectory("converter");
        cacheFolder = folder.resolve("cache");
        converter = new MediaConverter(new ConversionCache(cacheFolder));
    }

    @AfterMethod
    public void tearDown() throws Exception {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }

    private static File fixture(final String name) throws Exception {
        return new File(MediaConverterTest.class.getResource("/video/" + name).toURI());
    }

    private static List<String> ffprobe(final File file, final String... options) throws Exception {
        List<String> command = new ArrayList<>(List.of(
            Path.of(System.getProperty(Ffmpeg.DIRECTORY_PROPERTY), "ffprobe").toString(), "-v", "error"));
        command.addAll(List.of(options));
        command.addAll(List.of("-of", "csv=p=0", file.getPath()));
        Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(process.waitFor(), 0);
        return out.lines().map(line -> line.replaceAll(",+$", "")).filter(line -> !line.isBlank()).toList();
    }

    @DataProvider
    public Object[][] videos() {
        return new Object[][]{
            // file, codec tag of the copy, its size
            {"h264.mkv", "avc1", "64,48"},
            {"h264.ts", "avc1", "64,48"},
            {"mpeg4.avi", "hvc1", "320,240"},
            {"interlaced.mpg", "hvc1", "320,240"},
            {"late-vfr.webm", "hvc1", "320,240"},
            {"av1.mkv", "hvc1", "320,240"},
            {"deep.mkv", "hvc1", "320,240"},
            {"av1.mp4", "hvc1", "320,240"},
            {"fragmented.mp4", "avc1", "64,48"},
        };
    }

    @Test(dataProvider = "videos")
    public void everyFrameKeepsItsTime(final String name, final String tag, final String size) throws Exception {
        File original = fixture(name);
        File copy = converter.playableCopy(original, percent -> { });

        assertEquals(Mp4FrameTable.readVideoCodec(copy), tag);
        assertEquals(ffprobe(copy, "-select_streams", "v:0", "-show_entries", "stream=width,height"), List.of(size));
        // The file's first moment, of sound or picture, is time zero.
        double start = Double.parseDouble(ffprobe(original, "-show_entries", "format=start_time").get(0));
        List<Double> times = new ArrayList<>();
        for (String line : ffprobe(original, "-select_streams", "v:0",
            "-show_entries", "frame=best_effort_timestamp_time")) {
            String time = line.split(",", 2)[0];
            // An AVI does not time its last frame, which comes a thirtieth of a second after the one before.
            times.add(time.equals("N/A") ? times.get(times.size() - 1) + 1000.0 / 30
                : (Double.parseDouble(time) - start) * 1000);
        }
        FrameIndex frames = Mp4FrameTable.read(copy);
        assertEquals(frames.frameCount(), times.size());
        for (int i = 0; i < times.size(); i++) {
            assertEquals(frames.startMillis(i), times.get(i), 1.0, "frame " + i);
        }
    }

    @Test
    public void aDeepPictureStaysTenBit() throws Exception {
        File copy = converter.playableCopy(fixture("deep.mkv"), percent -> { });
        assertEquals(ffprobe(copy, "-show_entries", "stream=pix_fmt"), List.of("yuv420p10le"));
    }

    @Test
    public void soundBecomesAac() throws Exception {
        for (String name : List.of("tone.ogg", "mpeg4.avi", "late-vfr.webm")) {
            File copy = converter.playableCopy(fixture(name), percent -> { });
            assertEquals(ffprobe(copy, "-select_streams", "a", "-show_entries", "stream=codec_name"), List.of("aac"),
                name);
        }
    }

    /** Such as a microphone each for a parent and a child. The player mixes the tracks that are on. */
    @Test
    public void everySoundTrackIsKeptAndOn() throws Exception {
        File original = fixture("two-microphones.mkv");
        assertEquals(ffprobe(original, "-select_streams", "a", "-show_entries",
            "stream=codec_name:stream_disposition=default"), List.of("aac,1", "opus,0"), "the second is off");

        File copy = converter.playableCopy(original, percent -> { });

        assertEquals(ffprobe(copy, "-select_streams", "a", "-show_entries",
            "stream=codec_name:stream_disposition=default"), List.of("aac,1", "aac,1"));
    }

    @Test
    public void aCopyIsMadeOnceAndTheOriginalIsLeftAlone() throws Exception {
        File original = folder.resolve("a session: 1.avi").toFile();
        Files.copy(fixture("mpeg4.avi").toPath(), original.toPath());
        byte[] before = Files.readAllBytes(original.toPath());
        List<Integer> progress = new ArrayList<>();

        File copy = converter.playableCopy(original, progress::add);
        assertEquals(progress.get(0), Integer.valueOf(0));
        assertTrue(progress.get(progress.size() - 1) > 50, "the last told of: " + progress);
        assertEquals(Files.readAllBytes(original.toPath()), before);

        assertEquals(converter.playableCopy(original, percent -> {
            throw new AssertionError("made again");
        }), copy);

        assertTrue(original.setLastModified(1_000_000_000_000L));
        assertFalse(converter.playableCopy(original, percent -> { }).equals(copy), "a changed file has a new copy");
    }

    @Test
    public void whatIsNotMediaSaysSoAndLeavesNothing() throws Exception {
        File file = folder.resolve("notes.avi").toFile();
        Files.writeString(file.toPath(), "not a video");

        ConversionException error = expectThrows(ConversionException.class,
            () -> converter.playableCopy(file, percent -> { }));

        assertEquals(error.getMessage(),
            "Cannot open notes.avi: it is not a media file Watavyu can read, or it is damaged.");
        assertFalse(Files.exists(cacheFolder));
    }

    /** ffmpeg makes what it can of a file cut short, and calls it done. */
    @Test
    public void aCopyMissingPartOfTheRecordingIsRefused() throws Exception {
        File cut = fixture("cut-short.mkv");

        ConversionException error = expectThrows(ConversionException.class,
            () -> converter.playableCopy(cut, percent -> { }));

        assertTrue(error.getMessage().startsWith("Cannot open cut-short.mkv: only the first "), error.getMessage());
        assertTrue(error.getMessage().contains(" of its 5 seconds could be read"), error.getMessage());
    }

    /** A browser's recording does not say how long it is; the clip still has its length and progress. */
    @Test
    public void mediaThatDoesNotSayItsLengthIsMeasured() throws Exception {
        AtomicLong length = new AtomicLong();
        converter.playableCopy(fixture("live.webm"), new ConversionListener() {
            @Override
            public void progressed(final int percent) {
            }

            @Override
            public void inspected(final long durationMillis) {
                length.set(durationMillis);
            }
        });
        assertEquals(length.get(), 967, "the start of its last frame, of 30 at 30 fps");
    }

    @Test
    public void interruptingStopsTheConversionAndLeavesNothing() throws Exception {
        File original = longVideo();
        CountDownLatch started = new CountDownLatch(1);
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                converter.playableCopy(original, percent -> started.countDown());
            } catch (ConversionException | InterruptedException e) {
                thrown.set(e);
            }
        });
        thread.start();
        assertTrue(started.await(10, TimeUnit.SECONDS));
        thread.interrupt();
        thread.join(5_000);

        assertFalse(thread.isAlive());
        assertEquals(thrown.get().getClass(), InterruptedException.class);
        if (Files.exists(cacheFolder)) {
            try (Stream<Path> files = Files.list(cacheFolder)) {
                assertEquals(files.toList(), List.of());
            }
        }
        // Its turn is given up: the next one goes.
        converter.playableCopy(fixture("h264.mkv"), percent -> { });
    }

    /** An MPEG transport stream may be joined end to end, here to one that takes a while to copy. */
    private File longVideo() throws Exception {
        Path raw = folder.resolve("long.ts");
        byte[] once = Files.readAllBytes(fixture("h264.ts").toPath());
        try (OutputStream out = Files.newOutputStream(raw)) {
            for (int i = 0; i < 4_000; i++) {
                out.write(once);
            }
        }
        return raw.toFile();
    }
}
