package coda.gui;

import java.awt.Font;

/** Keeps output text at least as large as the surrounding Swing text. */
final class OutputTextScaling {
    // The body font size in /style.css, in logical pixels.
    private static final double BASE_FONT_SIZE = 15.0;

    private OutputTextScaling() { }

    static double fontScale(Font systemFont) {
        if (systemFont == null) {
            return 1.0;
        }
        // Desktop settings can encode text scaling in the logical font size.
        // Use that size rather than DPI; JavaFX already handles device scaling.
        return Math.max(1.0, systemFont.getSize2D() / BASE_FONT_SIZE);
    }
}
