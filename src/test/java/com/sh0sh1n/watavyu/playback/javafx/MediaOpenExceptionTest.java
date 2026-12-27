package com.sh0sh1n.watavyu.playback.javafx;

import javafx.scene.media.MediaException;
import org.testng.annotations.Test;

import java.io.File;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class MediaOpenExceptionTest {

    @Test
    public void unsupportedFileTypesSayWhatPlays() {
        String message = MediaOpenException.forMediaError("session.avi", MediaException.Type.MEDIA_UNSUPPORTED,
                "media type not supported", null).getMessage();

        assertTrue(message.startsWith("Cannot open session.avi: this file type is not supported."));
        assertTrue(message.endsWith(MediaOpenException.SUPPORTED_FORMAT));
    }

    @Test
    public void unsupportedMp4AndMovBlameTheCodec() {
        for (String name : new String[]{"clip.MP4", "clip.mov"}) {
            String message = MediaOpenException.forMediaError(name, MediaException.Type.MEDIA_UNSUPPORTED,
                    "unsupported codec", null).getMessage();

            assertTrue(message.contains("the video or audio codec is not supported"), message);
        }
    }

    @Test
    public void aCodecWithNoPictureIsNamed() {
        assertTrue(MediaOpenException.codecNotShown(new File("clip.mp4"), "av01").getMessage()
                .startsWith("Cannot open clip.mp4: its video is in a format Watavyu cannot show (AV1)."));
        assertTrue(MediaOpenException.codecNotShown(new File("clip.mov"), "rle ").getMessage().contains("(rle)"),
                "a codec without a known name goes by its code");
    }

    @Test
    public void unreadableFilesIncludeThePlayerDetail() {
        String message = MediaOpenException.forMediaError("clip.mp4", MediaException.Type.MEDIA_CORRUPTED,
                "bad header", null).getMessage();

        assertEquals(message, "Cannot open clip.mp4: the file could not be read (bad header).");
    }

    @Test
    public void otherErrorsKeepTheirMessage() {
        String message = MediaOpenException.from(new File("clip.mp4"),
            new ExecutionException(new IllegalStateException("boom"))).getMessage();

        assertEquals(message, "Cannot open clip.mp4: boom");
    }

    @Test
    public void timeoutsNameTheFileAndLimit() {
        assertEquals(MediaOpenException.timedOut(new File("clip.mp4"), 30, new TimeoutException()).getMessage(),
                "Cannot open clip.mp4: the player did not become ready within 30 seconds.");
    }
}
