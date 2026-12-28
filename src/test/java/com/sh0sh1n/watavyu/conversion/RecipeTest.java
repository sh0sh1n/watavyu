package com.sh0sh1n.watavyu.conversion;

import org.testng.annotations.Test;

import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/** Which video is copied as it is and which is converted, and what ffprobe's answer is read as. */
public class RecipeTest {

    private static MediaInfo video(final String container, final String codec, final String pixelFormat) {
        return new MediaInfo(container, 60_000, new MediaInfo.Video(0, codec, pixelFormat, 1920, 1080, 30), List.of());
    }

    @Test
    public void videoThePlayerDecodesIsCopied() {
        assertTrue(Recipe.copiesVideo(video("matroska,webm", "h264", "yuv420p")));
        assertTrue(Recipe.copiesVideo(video("mpegts", "h264", "yuv420p")));
        assertTrue(Recipe.copiesVideo(video("mov,mp4,m4a,3gp,3g2,mj2", "hevc", "yuv420p10le")));
        assertTrue(Recipe.options(video("mov,mp4,m4a,3gp,3g2,mj2", "hevc", "yuv420p")).contains("hvc1"),
            "HEVC tagged hev1 is tagged anew");
    }

    @Test
    public void otherVideoIsConverted() {
        assertFalse(Recipe.copiesVideo(video("matroska,webm", "vp9", "yuv420p")));
        assertFalse(Recipe.copiesVideo(video("matroska,webm", "h264", "yuv444p")), "colour the player may not decode");
        assertFalse(Recipe.copiesVideo(video("avi", "h264", "yuv420p")), "an AVI does not say when its frames show");
    }

    @Test
    public void roomForAConversionGrowsWithThePictureNotTheFile() {
        assertEquals(Recipe.roomNeeded(video("matroska", "h264", "yuv420p"), 1234), 1234);
        assertEquals(Recipe.roomNeeded(video("matroska", "vp9", "yuv420p"), 1234), 69_984_000);
    }

    @Test
    public void coverArtIsNotVideo() throws Exception {
        MediaInfo info = MediaInfo.parse("""
            {"streams": [
              {"index": 0, "codec_type": "video", "codec_name": "mjpeg", "disposition": {"attached_pic": 1}},
              {"index": 1, "codec_type": "audio", "codec_name": "flac"},
              {"index": 2, "codec_type": "audio", "codec_name": "aac"}],
             "format": {"format_name": "flac", "duration": "12.5"}}""");

        assertNull(info.video());
        assertEquals(info.audio(), List.of(new MediaInfo.Audio(1, "flac"), new MediaInfo.Audio(2, "aac")), "every track");
        assertEquals(info.durationMillis(), 12_500);
    }

    @Test
    public void soundInAnUnknownCodecIsPassedOver() throws Exception {
        MediaInfo info = MediaInfo.parse("""
            {"streams": [{"index": 0, "codec_type": "audio"},
              {"index": 1, "codec_type": "audio", "codec_name": "pcm_s16le"}], "format": {}}""");
        assertEquals(info.audio(), List.of(new MediaInfo.Audio(1, "pcm_s16le")));
    }

    @Test
    public void aPicturesDetailsAreRead() throws Exception {
        MediaInfo info = MediaInfo.parse("""
            {"streams": [{"index": 3, "codec_type": "video", "codec_name": "prores", "pix_fmt": "yuv422p10le",
              "width": 1280, "height": 720, "avg_frame_rate": "30000/1001"}],
             "format": {"format_name": "mov,mp4"}}""");

        assertEquals(info.video(), new MediaInfo.Video(3, "prores", "yuv422p10le", 1280, 720, 30000 / 1001.0));
        assertTrue(info.video().isDeep());
        assertEquals(info.durationMillis(), 0, "not said");
        assertFalse(video("avi", "mpeg4", "yuv420p").video().isDeep());
        assertEquals(Recipe.options(info).subList(0, 2), List.of("-map", "0:3"));
    }
}
