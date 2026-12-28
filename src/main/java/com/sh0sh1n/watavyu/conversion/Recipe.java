package com.sh0sh1n.watavyu.conversion;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * How ffmpeg makes an MP4 the player shows from a media file. H.264 and HEVC the player can decode are copied as they
 * are, losing nothing; other video becomes HEVC, encoded by the Mac's video hardware. Every frame keeps its time, and
 * every sound track is kept, to play together.
 */
final class Recipe {

    /** Changes when the recipes do, so copies made by older ones are made again. */
    static final int VERSION = 2;

    /** Containers that keep each frame's time, which copying needs. AVI, for one, does not. */
    private static final Set<String> TIMED_CONTAINERS = Set.of("matroska", "mov", "mpegts");

    /** The encoder's quality, from 1 to 100. */
    private static final String QUALITY = "65";

    /** Keyframes are a second apart, and at most this many frames. */
    private static final int MAX_KEYFRAME_INTERVAL = 120;

    /** Bits the encoder may need for a pixel, on the generous side: about 9 Mb/s for 1080p at 30 fps. */
    private static final double BITS_PER_PIXEL = 0.15;

    private static final double DEFAULT_RATE = 30;

    private Recipe() {
    }

    /** Returns whether the picture can be copied as it is. */
    static boolean copiesVideo(final MediaInfo info) {
        MediaInfo.Video video = info.video();
        if (video == null || Set.of(info.container().split(",")).stream().noneMatch(TIMED_CONTAINERS::contains)) {
            return false;
        }
        return switch (video.codec()) {
            case "h264" -> Set.of("yuv420p", "yuvj420p").contains(video.pixelFormat());
            case "hevc" -> Set.of("yuv420p", "yuvj420p", "yuv420p10le").contains(video.pixelFormat());
            default -> false;
        };
    }

    /** Returns ffmpeg's options between the input and the output file. */
    static List<String> options(final MediaInfo info) {
        List<String> options = new ArrayList<>();
        MediaInfo.Video video = info.video();
        if (video != null) {
            options.addAll(List.of("-map", "0:" + video.index()));
            if (copiesVideo(info)) {
                options.addAll(List.of("-c:v", "copy"));
            } else {
                options.addAll(encodeVideo(video));
            }
            // The one of each codec's two tags that the player shows.
            options.addAll(List.of("-tag:v", copiesVideo(info) && video.codec().equals("h264") ? "avc1" : "hvc1"));
        }
        for (int i = 0; i < info.audio().size(); i++) {
            MediaInfo.Audio track = info.audio().get(i);
            options.addAll(List.of("-map", "0:" + track.index()));
            options.addAll(track.codec().equals("aac") ? List.of("-c:a:" + i, "copy")
                : List.of("-c:a:" + i, "aac", "-b:a:" + i, "192k"));
            // An MP4's tracks are each on or off. The player mixes those that are on and leaves the others silent.
            options.addAll(List.of("-disposition:a:" + i, "default"));
        }
        options.addAll(List.of("-movflags", "+faststart", "-f", "mp4"));
        return options;
    }

    private static List<String> encodeVideo(final MediaInfo.Video video) {
        long second = Math.round(rate(video));
        return List.of("-c:v", "hevc_videotoolbox", "-allow_sw", "1", "-q:v", QUALITY,
            "-g", Long.toString(Math.max(1, Math.min(MAX_KEYFRAME_INTERVAL, second))),
            // Interlaced frames are filled in, one picture for each; others are left alone. Pixels that are not square,
            // as DV's and DVDs', are made so, and the encoder needs even sizes.
            "-vf", "bwdif=mode=send_frame:deint=interlaced,scale=trunc(iw*sar/2)*2:trunc(ih/2)*2,setsar=1",
            "-pix_fmt", video.isDeep() ? "p010le" : "yuv420p",
            // No frame is added or dropped to even out the rate, and times keep the original's clock: the encoder's own
            // counts in frames, and moves a picture that starts between two.
            "-fps_mode", "passthrough", "-enc_time_base:v", "demux");
    }

    /** Returns how much room the copy may take, in bytes. */
    static long roomNeeded(final MediaInfo info, final long sourceBytes) {
        if (info.video() == null || copiesVideo(info)) {
            return sourceBytes;
        }
        double pixels = (double) info.video().width() * info.video().height() * rate(info.video());
        return (long) (pixels * BITS_PER_PIXEL / 8 * info.durationMillis() / 1000);
    }

    private static double rate(final MediaInfo.Video video) {
        return video.framesPerSecond() > 0 ? video.framesPerSecond() : DEFAULT_RATE;
    }
}
