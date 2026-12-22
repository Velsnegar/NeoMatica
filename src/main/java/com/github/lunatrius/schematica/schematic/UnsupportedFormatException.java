package com.github.lunatrius.schematica.schematic;

import java.io.IOException;

public class UnsupportedFormatException extends IOException {
    public UnsupportedFormatException(final String format) {
        super("Unsupported schematic format: " + format);
    }
}
