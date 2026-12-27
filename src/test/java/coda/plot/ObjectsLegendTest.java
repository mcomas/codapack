package coda.plot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import coda.plot2.TernaryPlot2dDisplay;
import coda.plot2.objects.Ternary2dCurveObject;
import coda.plot2.objects.Ternary2dDataObject;
import coda.plot2.objects.Ternary2dGridObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class ObjectsLegendTest {
    private static final double[][] ROWS = { { 1, 2, 3 }, { 3, 2, 1 } };

    /** Whether the color appears in the top left corner, where the legend is. */
    private static boolean inLegend(TernaryPlot2dDisplay display, Color color) {
        BufferedImage image = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        display.setSize(800, 600);
        display.paintComponent(g);
        g.dispose();
        for (int x = 0; x < 34; x++)
            for (int y = 0; y < 80; y++)
                if (image.getRGB(x, y) == color.getRGB()) return true;
        return false;
    }

    @Test
    void legendShowsTheColorsOfEachObjectOnlyWhenEnabled() {
        TernaryPlot2dDisplay display = new TernaryPlot2dDisplay(new String[] { "X", "Y", "Z" });
        display.addCoDaObject(new Ternary2dGridObject(display, new double[] { 0.5 }));
        Ternary2dDataObject data = new Ternary2dDataObject(display, ROWS);
        data.setColor(Color.green);
        display.addCoDaObject(data);
        Ternary2dCurveObject curve = new Ternary2dCurveObject(display, ROWS);
        curve.setColor(Color.red);
        curve.setSize(3);
        display.addCoDaObject(curve);

        assertFalse(inLegend(display, Color.green));
        display.setShowLegend(true);
        assertTrue(inLegend(display, Color.green));
        assertTrue(inLegend(display, Color.red));
    }

    @Test
    void namesAreOptionalAndGridsAreNotListed() {
        TernaryPlot2dDisplay display = new TernaryPlot2dDisplay(new String[] { "X", "Y", "Z" });
        Ternary2dDataObject data = new Ternary2dDataObject(display, ROWS);
        assertEquals("Data", data.getLegendText());
        data.setName(" Own samples ");
        assertEquals("Own samples", data.getLegendText());
        assertEquals("Data (Own samples)", data.toString());
        data.setName(" ");
        assertEquals("Data", data.toString());
        assertNull(new Ternary2dGridObject(display, new double[] { 0.5 }).getLegendText());
    }
}
