package coda.plot;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import coda.plot2.PlotUtils;
import java.awt.Color;
import org.junit.jupiter.api.Test;

class LevelColorsTest {
    private static double luminance(Color c) {
        return (0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue()) / 255;
    }

    @Test
    void shadesFollowTheOrderOfTheLevelsNotTheirPosition() {
        Color[] colors = PlotUtils.levelColors(Color.black, new double[] { 0.99, 0.90, 0.95, 0.90 });
        assertArrayEquals(new Color[] { new Color(153, 153, 153), Color.black, new Color(77, 77, 77), Color.black },
                colors);
    }

    @Test
    void aSingleLevelKeepsTheColor() {
        assertEquals(Color.red, PlotUtils.levelColors(Color.red, new double[] { 0.95 })[0]);
    }

    @Test
    void shadesOfEveryGroupColorAreDistinctAndVisibleOnWhite() {
        CoDaDisplayConfiguration config = new CoDaDisplayConfiguration();
        config.setDefaultColor();
        for (int group = 0; group < 10; group++) {
            Color[] shades = PlotUtils.levelColors(config.getColor("data", group), new double[] { 0.90, 0.95, 0.99 });
            for (int i = 0; i < 3; i++) {
                assertTrue(luminance(shades[i]) < 0.75, "group " + group + " is too light: " + shades[i]);
                if (i > 0) assertTrue(luminance(shades[i]) - luminance(shades[i - 1]) > 0.05, "group " + group);
            }
        }
    }
}
