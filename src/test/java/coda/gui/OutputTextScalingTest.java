package coda.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Font;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OutputTextScalingTest {
    private Font font(float size) {
        return new Font(Font.SANS_SERIF, Font.PLAIN, 12).deriveFont(size);
    }

    @ParameterizedTest
    @ValueSource(floats = { 12f, 13.333f, 15f })
    void normalLogicalFontsKeepExistingSizeEvenOnHiDpiDisplays(float size) {
        assertEquals(1.0, OutputTextScaling.fontScale(font(size)));
    }

    @ParameterizedTest
    @ValueSource(floats = { 20f, 22.5f, 26.667f, 30f })
    void enlargedSystemFontsGiveOutputTheSameLogicalTextSize(float size) {
        double scale = OutputTextScaling.fontScale(font(size));
        assertEquals(size, 15.0 * scale, 0.001);
    }

    @Test
    void missingSystemFontKeepsTheDefault() {
        assertEquals(1.0, OutputTextScaling.fontScale(null));
    }
}
