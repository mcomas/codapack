package coda.plot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LegendRenderingTest {
    private static class GroupLegend extends AbstractCoDaDisplay {
        GroupLegend(float pointSize) {
            config.setDefaultSize();
            config.setDefaultColor();
            config.setSize("data", pointSize);
            for (int i = 0; i < 4; i++) {
                legendNames.add(new LegendItem("Group Hg", "data" + i));
            }
            setSize(300, 240);
        }

        public void scale(double k) { }
        public void zoom(double dzoom) { }
        public void translate(double x, double y) { }
        public void transformData() { }
    }

    private BufferedImage render(double scale, float pointSize) {
        GroupLegend legend = new GroupLegend(pointSize);
        BufferedImage image = new BufferedImage((int)(300 * scale),
                (int)(240 * scale), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            legend.paintComponent(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    // Find visible rows separated by at least one completely blank scanline.
    private List<Integer> inkBandHeights(BufferedImage image, int fromX, int toX) {
        List<Integer> heights = new ArrayList<>();
        int height = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            boolean ink = false;
            for (int x = fromX; x < toX; x++) {
                if ((image.getRGB(x, y) & 0xFFFFFF) != 0xFFFFFF) {
                    ink = true;
                    break;
                }
            }
            if (ink) {
                height++;
            } else if (height > 0) {
                heights.add(height);
                height = 0;
            }
        }
        if (height > 0) heights.add(height);
        return heights;
    }

    @ParameterizedTest
    @ValueSource(doubles = { 1.0, 1.5, 2.0 })
    void fourGroupLabelsStayCompactAndSeparateAtEachDisplayScale(double scale) {
        BufferedImage image = render(scale, 3f);
        List<Integer> labels = inkBandHeights(image, (int)(30 * scale), image.getWidth());
        assertEquals(4, labels.size(), "Each group must have a separate text row");
        for (int height : labels) {
            assertTrue(height <= 16 * scale, "Legend text must follow the display scale only once");
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = { 1.0, 2.0 })
    void largeMarkersAlsoHaveSeparateRows(double scale) {
        BufferedImage image = render(scale, 8f);
        assertEquals(4, inkBandHeights(image, 0, (int)(29 * scale)).size(),
                "Legend markers must not overlap when point size is increased");
        assertEquals(4, inkBandHeights(image, (int)(30 * scale), image.getWidth()).size());
    }
}
