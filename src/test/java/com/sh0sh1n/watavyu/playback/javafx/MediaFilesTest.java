package com.sh0sh1n.watavyu.playback.javafx;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

import java.io.File;

/** Watavyu opens media the player plays and media it can convert; other files open as projects. */
public class MediaFilesTest {

    @Test
    public void videoAndAudioAreMedia() {
        for (String name : new String[]{"cam.mp4", "cam.MP4", "cam.m4v", "cam.mov", "cam.MOV", "voice.m4a", "voice.mp3", "voice.wav",
            "voice.aif", "voice.AIFF", "cam.avi", "cam.MKV", "cam.webm", "tape.dv", "voice.flac"}) {
            assertTrue(JavaFxVideoPlugin.isMediaFile(new File("/study/" + name)), name);
            assertTrue(JavaFxVideoPlugin.VIDEO_FILE_FILTER.accept(new File("/study/" + name)), name);
        }
    }

    @Test
    public void projectsAndOtherFilesAreNot() {
        for (String name : new String[]{"study.watavyu.json", "old.opf", "data.csv", "cam.jpg", "mp4", "notes"}) {
            assertFalse(JavaFxVideoPlugin.isMediaFile(new File("/study/" + name)), name);
        }
    }

    /** What the player plays is not converted; what it cannot open, or would show nothing of, is. */
    @Test
    public void onlyWhatThePlayerCannotPlayIsConverted() throws Exception {
        for (String name : new String[]{"cfr-bframes.mp4", "cfr-bframes.mov", "vfr.mp4"}) {
            assertTrue(JavaFxVideoPlugin.playsDirectly(fixture(name)), name);
        }
        for (String name : new String[]{"h264.mkv", "mpeg4.avi", "tone.ogg", "av1.mp4", "fragmented.mp4"}) {
            assertFalse(JavaFxVideoPlugin.playsDirectly(fixture(name)), name);
        }
        assertTrue(JavaFxVideoPlugin.playsDirectly(new File("/study/voice.WAV")), "audio goes by its name");
    }

    private static File fixture(final String name) throws Exception {
        return new File(MediaFilesTest.class.getResource("/video/" + name).toURI());
    }
}
