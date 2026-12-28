package com.sh0sh1n.watavyu.playback.javafx;

import javafx.scene.media.MediaException;
import org.testng.annotations.Test;

import java.io.File;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import static org.testng.Assert.assertEquals;

public class MediaOpenExceptionTest {

    @Test
    public void unsupportedMediaBlamesItsFormat() {
        assertEquals(MediaOpenException.forMediaError("clip.mp4", MediaException.Type.MEDIA_UNSUPPORTED,
                "unsupported codec", null).getMessage(),
                "Cannot open clip.mp4: its video or sound is in a format the player does not support.");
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
