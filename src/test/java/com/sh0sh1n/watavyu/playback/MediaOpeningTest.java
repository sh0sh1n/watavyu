package com.sh0sh1n.watavyu.playback;

import com.sh0sh1n.watavyu.conversion.ConversionCache;
import com.sh0sh1n.watavyu.conversion.MediaConverter;
import com.sh0sh1n.watavyu.playback.javafx.MediaOpenException;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** By which file a player opens media: the file itself, or its converted copy. */
public class MediaOpeningTest {

    private final StreamViewer viewer = mock(StreamViewer.class);
    private MediaOpening opening;
    private List<File> tried;

    @BeforeMethod
    public void setUp() {
        opening = new MediaOpening(new MediaConverter(ConversionCache.ofUser()));
        tried = new ArrayList<>();
    }

    private static File fixture(final String name) throws Exception {
        return new File(MediaOpeningTest.class.getResource("/video/" + name).toURI());
    }

    private static MediaOpenException refusal(final boolean unsupported) {
        MediaOpenException refusal = mock(MediaOpenException.class);
        when(refusal.isUnsupported()).thenReturn(unsupported);
        return refusal;
    }

    private StreamViewer open(final File playable) {
        tried.add(playable);
        return viewer;
    }

    @Test
    public void onlyMediaThePlayerCannotPlayGoesByACopy() throws Exception {
        assertSame(opening.open(fixture("cfr-bframes.mp4"), this::open, percent -> { }), viewer);
        assertEquals(tried, List.of(fixture("cfr-bframes.mp4")));

        opening.open(fixture("h264.mkv"), this::open, percent -> { });
        assertEquals(tried.size(), 2);
        assertNotEquals(tried.get(1), fixture("h264.mkv"));
    }

    /** A codec not known beforehand to fail is converted once the player refuses it. */
    @Test
    public void mediaThePlayerRefusesForItsFormatIsConverted() throws Exception {
        File mp4 = fixture("vfr.mp4");
        MediaOpenException refusal = refusal(true);
        opening.open(mp4, playable -> {
            if (playable.equals(mp4)) {
                throw refusal;
            }
            return open(playable);
        }, percent -> { });
        assertEquals(tried.size(), 1);
    }

    @Test
    public void anyOtherFailureIsReported() throws Exception {
        MediaOpenException failure = refusal(false);
        assertSame(expectThrows(MediaOpenException.class, () -> opening.open(fixture("vfr.mp4"), playable -> {
            tried.add(playable);
            throw failure;
        }, percent -> { })), failure);
        assertEquals(tried.size(), 1);
    }

    @Test
    public void aCopyThatDoesNotOpenIsMadeAgainNextTime() throws Exception {
        MediaOpenException failure = refusal(false);
        expectThrows(MediaOpenException.class, () -> opening.open(fixture("h264.ts"), playable -> {
            tried.add(playable);
            throw failure;
        }, percent -> { }));

        assertFalse(tried.get(0).exists());
        opening.open(fixture("h264.ts"), this::open, percent -> { });
        assertTrue(tried.get(1).exists());
    }

    @Test
    public void onceCancelledItConvertsNothing() throws Exception {
        opening.cancel();

        assertTrue(opening.isCancelled());
        File avi = fixture("mpeg4.avi");
        expectThrows(InterruptedException.class, () -> opening.open(avi, this::open, percent -> { }));
        assertEquals(tried, List.of());
        assertFalse(Thread.currentThread().isInterrupted());
    }
}
