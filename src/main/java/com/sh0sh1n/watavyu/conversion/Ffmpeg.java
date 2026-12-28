package com.sh0sh1n.watavyu.conversion;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/**
 * Runs the ffmpeg and ffprobe the app carries (third_party/ffmpeg), each in a process of its own, so media that crashes
 * them does not take the app along. A call blocks until its program ends; interrupting the calling thread ends it.
 */
final class Ffmpeg {

    /** Names the folder that holds the programs. The build and the app's launcher set it. */
    static final String DIRECTORY_PROPERTY = "watavyu.ffmpegDir";

    private static final String PROGRESS = "out_time_us=";

    private static final Logger logger = LogManager.getLogger(Ffmpeg.class);

    /** Guards what follows. */
    private static final Object LOCK = new Object();

    /** The programs running now, each with the file it writes, if it does. They end with the app. */
    private static final Map<Process, Optional<Path>> RUNNING = new HashMap<>();

    /** Whether the app is quitting, so that nothing more is started. */
    private static boolean quitting;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(Ffmpeg::quit, "stop-ffmpeg"));
    }

    private Ffmpeg() {
    }

    /** What a program did: how it ended, and the errors it printed. */
    private record Ended(int status, String errors) {
    }

    /**
     * Inspects a media file.
     *
     * @throws ConversionException if it is not media FFmpeg reads
     */
    static MediaInfo inspect(final File file) throws ConversionException, InterruptedException {
        StringBuilder json = new StringBuilder();
        try {
            Ended ended = run(List.of(program("ffprobe"), "-v", "error", "-show_format", "-show_streams", "-of", "json",
                file.getAbsolutePath()), Optional.empty(), line -> json.append(line).append('\n'));
            if (ended.status() != 0) {
                logger.warn("ffprobe cannot read " + file + ": " + ended.errors());
                throw new ConversionException(file, "it is not a media file Watavyu can read, or it is damaged.");
            }
            MediaInfo info = MediaInfo.parse(json.toString());
            return info.durationMillis() > 0 ? info : info.withDuration(lastMoment(file));
        } catch (IOException e) {
            throw new ConversionException(file, "it could not be inspected (" + e.getMessage() + ").", e);
        }
    }

    /** Finds how long media is that does not say, as a browser's recording, by reading through it to its end. */
    private static long lastMoment(final File file) throws IOException, InterruptedException {
        AtomicReference<Double> last = new AtomicReference<>(0.0);
        run(List.of(program("ffprobe"), "-v", "error", "-show_entries", "packet=pts_time", "-of", "csv=p=0",
            file.getAbsolutePath()), Optional.empty(), line -> {
                String time = line.split(",", 2)[0];
                if (!time.isEmpty() && Character.isDigit(time.charAt(0))) {
                    last.accumulateAndGet(Double.valueOf(time), Math::max);
                }
            });
        return Math.round(last.get() * 1000);
    }

    /**
     * Makes a file from another.
     *
     * @param options  the options between the input and the output
     * @param progress told how far into the media it is, in milliseconds
     * @return whether it read the whole file without an error; if not, it may have stopped short
     */
    static boolean convert(final File from, final List<String> options, final Path to, final LongConsumer progress)
            throws ConversionException, InterruptedException {
        List<String> command = new ArrayList<>(List.of(program("ffmpeg"), "-nostdin", "-v", "error", "-nostats",
            "-progress", "pipe:1", "-y", "-i", from.getAbsolutePath()));
        command.addAll(options);
        command.add(to.toString());
        logger.info("Convert " + from + ": " + String.join(" ", options));
        try {
            Ended ended = run(command, Optional.of(to), line -> {
                // Its value is N/A until the first frame is written.
                if (line.startsWith(PROGRESS) && line.length() > PROGRESS.length()
                        && Character.isDigit(line.charAt(PROGRESS.length()))) {
                    progress.accept(Long.parseLong(line.substring(PROGRESS.length())) / 1000);
                }
            });
            if (ended.status() != 0) {
                logger.error("ffmpeg cannot convert " + from + ": " + ended.errors());
                String[] errors = ended.errors().strip().split("\n", -1);
                throw new ConversionException(from, "it could not be converted ("
                    + (errors[0].isEmpty() ? "ffmpeg ended with status " + ended.status() : errors[errors.length - 1])
                    + ").");
            }
            if (!ended.errors().isBlank()) {
                logger.warn("ffmpeg converted " + from + " in spite of: " + ended.errors());
            }
            return ended.errors().isBlank();
        } catch (IOException e) {
            throw new ConversionException(from, "it could not be converted (" + e.getMessage() + ").", e);
        }
    }

    private static String program(final String name) {
        return Path.of(System.getProperty(DIRECTORY_PROPERTY, ""), name).toString();
    }

    /** Ends what is running as the app quits, and deletes what it had not finished writing. */
    private static void quit() {
        synchronized (LOCK) {
            quitting = true;
            RUNNING.forEach((process, output) -> {
                process.destroyForcibly().onExit().join();
                output.ifPresent(Ffmpeg::deleteUnfinished);
            });
        }
    }

    private static void deleteUnfinished(final Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            // Cleared from the cache at a later launch (ConversionCache).
            logger.warn("Cannot delete " + file, e);
        }
    }

    /** Starts a command that writes that file, if any. */
    private static Process start(final List<String> command, final Path errors, final Optional<Path> output)
            throws IOException, InterruptedException {
        synchronized (LOCK) {
            if (quitting) {
                throw new InterruptedException("The app is quitting");
            }
            Process process = new ProcessBuilder(command).redirectError(errors.toFile()).start();
            RUNNING.put(process, output);
            return process;
        }
    }

    /** Runs a command, handing over each line it prints as it comes. */
    private static Ended run(final List<String> command, final Optional<Path> output, final Consumer<String> lines)
            throws IOException, InterruptedException {
        // Errors go to a file, so a program with many never waits for someone to read them.
        Path errors = Files.createTempFile("watavyu-ffmpeg", ".txt");
        try {
            Process process = start(command, errors, output);
            try {
                Thread reader = Thread.ofVirtual().name("read-ffmpeg").start(() -> readLines(process, lines));
                int status = process.waitFor();
                reader.join();
                return new Ended(status, Files.readString(errors, StandardCharsets.ISO_8859_1));
            } finally {
                process.destroyForcibly();
                synchronized (LOCK) {
                    RUNNING.remove(process);
                }
            }
        } finally {
            Files.deleteIfExists(errors);
        }
    }

    private static void readLines(final Process process, final Consumer<String> lines) {
        try (InputStream out = process.getInputStream();
             BufferedReader reader = new BufferedReader(new InputStreamReader(out, StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                lines.accept(line);
            }
        } catch (IOException e) {
            logger.debug("ffmpeg's output ended early", e);
        }
    }
}
