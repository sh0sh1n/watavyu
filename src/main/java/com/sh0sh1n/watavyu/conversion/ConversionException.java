package com.sh0sh1n.watavyu.conversion;

import java.io.File;

/** A media file could not be made playable. The message is written for the person who chose the file. */
public final class ConversionException extends Exception {

    private static final long serialVersionUID = 1L;

    ConversionException(final File file, final String reason) {
        super("Cannot open " + file.getName() + ": " + reason);
    }

    ConversionException(final File file, final String reason, final Throwable cause) {
        super("Cannot open " + file.getName() + ": " + reason, cause);
    }
}
