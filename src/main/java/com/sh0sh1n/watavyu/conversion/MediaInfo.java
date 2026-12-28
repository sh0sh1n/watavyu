package com.sh0sh1n.watavyu.conversion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What ffprobe says of a media file.
 *
 * @param container      FFmpeg's name for its format, such as {@code matroska,webm}
 * @param durationMillis its length, 0 if it does not say
 * @param video          its picture, or null for audio alone
 * @param audio          its sound tracks, in order; empty for none
 */
record MediaInfo(String container, long durationMillis, Video video, List<Audio> audio) {

    /** Pixel formats of more than 8 bits, such as {@code yuv420p10le}. */
    private static final Pattern DEEP = Pattern.compile(".*(9|1[0-6])(le|be)");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * The picture's stream.
     *
     * @param index           its place among the file's streams
     * @param codec           FFmpeg's name for its codec, such as {@code h264}
     * @param pixelFormat     how a pixel is stored, such as {@code yuv420p}; empty if unknown
     * @param width           in pixels
     * @param height          in pixels
     * @param framesPerSecond its average rate, 0 if unknown
     */
    record Video(int index, String codec, String pixelFormat, int width, int height, double framesPerSecond) {

        boolean isDeep() {
            return DEEP.matcher(pixelFormat).matches();
        }
    }

    /**
     * A sound track's stream.
     *
     * @param index its place among the file's streams
     * @param codec FFmpeg's name for its codec, such as {@code aac}
     */
    record Audio(int index, String codec) {
    }

    MediaInfo {
        audio = List.copyOf(audio);
    }

    MediaInfo withDuration(final long millis) {
        return new MediaInfo(container, millis, video, audio);
    }

    /** Reads the JSON that {@code ffprobe -show_format -show_streams} prints. */
    static MediaInfo parse(final String json) throws IOException {
        JsonNode root = MAPPER.readTree(json);
        Video video = null;
        List<Audio> audio = new ArrayList<>();
        for (JsonNode stream : root.path("streams")) {
            String type = stream.path("codec_type").asText();
            int index = stream.path("index").asInt();
            // A codec FFmpeg does not know has no name; sound in one is passed over.
            String codec = stream.path("codec_name").asText("");
            // Cover art is a video stream of one picture, and not what the file is of.
            boolean picture = stream.path("disposition").path("attached_pic").asInt() == 1;
            if (video == null && type.equals("video") && !picture) {
                video = new Video(index, codec, stream.path("pix_fmt").asText(""), stream.path("width").asInt(),
                    stream.path("height").asInt(), rate(stream.path("avg_frame_rate").asText("")));
            } else if (type.equals("audio") && !codec.isEmpty() && !codec.equals("unknown")) {
                audio.add(new Audio(index, codec));
            }
        }
        JsonNode format = root.path("format");
        return new MediaInfo(format.path("format_name").asText(""),
            Math.round(format.path("duration").asDouble(0) * 1000), video, audio);
    }

    /** Returns a rate written as a fraction, such as {@code 30000/1001}, or 0 if it is not one. */
    private static double rate(final String fraction) {
        int slash = fraction.indexOf('/');
        if (slash < 0) {
            return 0;
        }
        double over = Double.parseDouble(fraction.substring(slash + 1));
        return over > 0 ? Double.parseDouble(fraction.substring(0, slash)) / over : 0;
    }
}
