package com.sh0sh1n.watavyu.playback;

import com.sh0sh1n.watavyu.conversion.ConversionCache;
import com.sh0sh1n.watavyu.conversion.MediaConverter;
import org.testng.annotations.Test;

import java.io.File;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

public class MediaOpeningTest {

    private final MediaOpening opening = new MediaOpening(new MediaConverter(ConversionCache.ofUser()));

    private static File fixture(final String name) throws Exception {
        return new File(MediaOpeningTest.class.getResource("/video/" + name).toURI());
    }

    @Test
    public void onlyMediaThePlayerCannotPlayGoesByACopy() throws Exception {
        File mp4 = fixture("cfr-bframes.mp4");
        assertEquals(opening.playableFile(mp4, percent -> { }), mp4);

        assertNotEquals(opening.playableFile(fixture("h264.mkv"), percent -> { }), fixture("h264.mkv"));
    }

    @Test
    public void onceCancelledItConvertsNothing() throws Exception {
        MediaOpening cancelled = new MediaOpening(new MediaConverter(ConversionCache.ofUser()));
        assertFalse(cancelled.isCancelled());
        cancelled.cancel();

        assertTrue(cancelled.isCancelled());
        File avi = fixture("mpeg4.avi");
        expectThrows(InterruptedException.class, () -> cancelled.playableFile(avi, percent -> { }));
        assertFalse(Thread.currentThread().isInterrupted());
    }
}
