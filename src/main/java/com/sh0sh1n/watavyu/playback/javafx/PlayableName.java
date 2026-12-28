/*
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.sh0sh1n.watavyu.playback.javafx;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * The name OpenJFX opens a media file by. OpenJFX judges a file by its extension and refuses {@code .mov}, though
 * AVFoundation, which plays it, reads QuickTime as it does MP4. Such a file opens through a symbolic link that ends in
 * {@code .mp4}, in a temporary folder of its own; the file is neither copied nor touched.
 */
final class PlayableName {

    private static final Logger logger = LogManager.getLogger(PlayableName.class);

    private final File playable;

    /** The link's folder, or null when the file opens by its own name. */
    private final Path folder;

    private PlayableName(final File playable, final Path folder) {
        this.playable = playable;
        this.folder = folder;
    }

    /**
     * Returns the name to open the file by, making its link if it needs one.
     *
     * @throws IOException if the link cannot be made
     */
    static PlayableName of(final File file) throws IOException {
        if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".mov")) {
            return new PlayableName(file, null);
        }
        Path folder = Files.createTempDirectory("watavyu-mov-");
        Path link = folder.resolve("media.mp4");
        try {
            Files.createSymbolicLink(link, file.toPath().toAbsolutePath());
        } catch (IOException e) {
            Files.delete(folder);
            throw e;
        }
        return new PlayableName(link.toFile(), folder);
    }

    File file() {
        return playable;
    }

    /** Removes the link, if there is one, once the player is done with it. The media file stays. */
    void remove() {
        if (folder == null) {
            return;
        }
        try {
            Files.deleteIfExists(playable.toPath());
            Files.deleteIfExists(folder);
        } catch (IOException e) {
            // macOS clears its temporary folder in time.
            logger.warn("Cannot remove the link " + playable, e);
        }
    }
}
