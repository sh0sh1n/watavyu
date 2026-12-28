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

import java.util.Set;

/**
 * The video codecs OpenJFX opens without an error and then shows no picture for, by the four-character code an MP4 or
 * QuickTime file gives them. The code is checked before a file opens. A codec not known to fail is left to the player.
 */
final class VideoCodecs {

    /** AV1, VP9, H.264 tagged avc3, HEVC tagged hev1 and the kinds of ProRes ({@code VideoCodecIntegrationTest}). */
    private static final Set<String> NOT_SHOWN = Set.of("av01", "vp09", "avc3", "hev1", "apco", "apcs", "apcn", "apch",
            "ap4h", "ap4x");

    private VideoCodecs() {
    }

    static boolean isShown(final String code) {
        return !NOT_SHOWN.contains(code);
    }
}
