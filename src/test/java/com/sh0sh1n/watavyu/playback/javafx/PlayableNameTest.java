package com.sh0sh1n.watavyu.playback.javafx;

import org.testng.annotations.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class PlayableNameTest {

    @Test
    public void quickTimeOpensThroughALinkThatIsRemoved() throws Exception {
        Path movie = Files.createTempFile("session", ".MOV");
        try {
            Files.writeString(movie, "movie");
            PlayableName name = PlayableName.of(movie.toFile());
            Path link = name.file().toPath();

            assertTrue(link.toString().endsWith(".mp4"));
            assertTrue(Files.isSymbolicLink(link), "linked, not copied");
            assertTrue(Files.isSameFile(link, movie));

            name.remove();
            assertFalse(Files.exists(link.getParent()));
            assertEquals(Files.readString(movie), "movie");
        } finally {
            Files.delete(movie);
        }
    }

    @Test
    public void otherFilesOpenByTheirOwnNameAndStay() throws Exception {
        Path video = Files.createTempFile("session", ".mp4");
        try {
            PlayableName name = PlayableName.of(video.toFile());
            assertEquals(name.file(), new File(video.toString()));
            name.remove();
            assertTrue(Files.exists(video));
        } finally {
            Files.delete(video);
        }
    }
}
