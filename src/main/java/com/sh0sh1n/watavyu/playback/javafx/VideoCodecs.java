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

import java.util.Map;

/**
 * The video codecs OpenJFX opens without an error and then shows no picture for, by the four-character code an MP4 or
 * QuickTime file gives them. The code is checked before a file opens. A codec not known to fail is left to the player.
 */
final class VideoCodecs {

    /** Codes that show nothing, with the names people know them by ({@code VideoCodecIntegrationTest}). */
    private static final Map<String, String> NOT_SHOWN = Map.of(
            "av01", "AV1",
            "vp09", "VP9",
            "avc3", "H.264 tagged avc3",
            "hev1", "HEVC tagged hev1",
            "apco", "ProRes",
            "apcs", "ProRes",
            "apcn", "ProRes",
            "apch", "ProRes",
            "ap4h", "ProRes",
            "ap4x", "ProRes");

    private VideoCodecs() {
    }

    static boolean isShown(final String code) {
        return !NOT_SHOWN.containsKey(code);
    }

    /** Returns the codec's name, or its code if it is not one of those that show nothing. */
    static String name(final String code) {
        return NOT_SHOWN.getOrDefault(code, code.strip());
    }
}
