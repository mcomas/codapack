package coda.plot;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Stroke;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;

import coda.CoDaStats;
import coda.plot.TernaryPlot2dDisplay.TernaryPlot2dBuilder;
import coda.plot.TernaryPlot3dDisplay.TernaryPlot3dBuilder;

/**
 * Checks that the centre shown by "Show Center" belongs to the geometry of
 * the ternary and quaternary plots: it follows moving, zooming, rotating and
 * centring, as the data points do. Runs headless.
 */
class TernaryCenterTest {

    private static final double EPS = 1e-10;

    // Parts in rows, observations in columns.
    private static final double[][] DATA3 = {
        { 10, 20, 30, 15, 5 },
        { 60, 50, 40, 55, 70 },
        { 30, 30, 30, 30, 25 } };

    private static final double[][] DATA4 = {
        { 10, 20, 30, 15, 5 },
        { 40, 30, 20, 35, 50 },
        { 20, 20, 20, 20, 15 },
        { 30, 30, 30, 30, 30 } };

    private static double[] expected2d(TernaryPlot2dDisplay d, double[] composition) {
        double[] t = CoDaStats.ternaryTransform(composition[0], composition[1], composition[2]);
        return d.transform(t[0], t[1], new double[2]);
    }

    @Test
    void centerFollowsMovingAndZooming2d() {
        TernaryPlot2dDisplay d = new TernaryPlot2dBuilder(new String[] { "A", "F", "M" }, DATA3).build();
        double[] center = CoDaStats.center(DATA3);
        d.transformData();
        assertArrayEquals(expected2d(d, center), d.C, EPS);

        double[] before = d.C.clone();
        double[] pointBefore = d.Z[0].clone();
        d.translate(0.1, -0.05);
        d.transformData();
        // A translation moves the centre exactly as it moves the data points.
        assertEquals(d.Z[0][0] - pointBefore[0], d.C[0] - before[0], EPS);
        assertEquals(d.Z[0][1] - pointBefore[1], d.C[1] - before[1], EPS);

        d.zoom(1.5);
        d.transformData();
        assertArrayEquals(expected2d(d, center), d.C, EPS);
    }

    @Test
    void centredDataHaveTheirCentreAtTheBarycentre2d() {
        TernaryPlot2dDisplay d = new TernaryPlot2dBuilder(new String[] { "A", "F", "M" }, DATA3).build();
        d.setCentered(true);
        double[] centredCenter = CoDaStats.center(CoDaStats.centerData(DATA3));
        assertArrayEquals(CoDaStats.ternaryTransform(centredCenter[0], centredCenter[1], centredCenter[2]),
                d.origCenter, 1e-8);
        assertArrayEquals(new double[] { 0, 0 }, d.origCenter, 1e-8);

        d.setCentered(false);
        double[] center = CoDaStats.center(DATA3);
        assertArrayEquals(CoDaStats.ternaryTransform(center[0], center[1], center[2]), d.origCenter, EPS);
    }

    @Test
    void crossIsDrawnOnTheCentre2d() {
        TernaryPlot2dDisplay d = new TernaryPlot2dBuilder(new String[] { "A", "F", "M" }, DATA3).build();
        d.translate(0.05, 0.02);
        d.zoom(1.3);
        d.transformData();
        d.showCenter(true);

        BufferedImage img = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        d.paintComponent(g2, 400, 400);
        g2.dispose();

        Point2D o = d.getGeometry().transform(new Point2D.Double(d.C[0], d.C[1]), null);
        int x = (int) Math.round(o.getX());
        int y = (int) Math.round(o.getY());
        // Centre and the end of the horizontal and vertical arms are black.
        for (int[] p : new int[][] { { x, y }, { x + 5, y }, { x, y - 5 } }) {
            Color c = new Color(img.getRGB(p[0], p[1]));
            assertTrue(c.getRed() < 80 && c.getGreen() < 80 && c.getBlue() < 80,
                    "pixel " + p[0] + "," + p[1] + " is " + c);
        }
    }

    @Test
    void centerFollowsRotationAndCentring3d() {
        TernaryPlot3dDisplay d = new TernaryPlot3dBuilder(new String[] { "A", "B", "C", "D" }, DATA4).build();
        double[] center = CoDaStats.center(DATA4);
        double[] t = CoDaStats.ternaryTransform(center[0], center[1], center[2], center[3]);

        d.rotateXY(0.4, -0.3);
        d.translate(0.1, 0.05);
        d.transformData();
        assertArrayEquals(d.transform(t[0], t[1], t[2], new double[3]), d.C, EPS);

        d.setCentered(true);
        d.transformData();
        assertArrayEquals(new double[] { 0, 0, 0 }, d.origCenter, 1e-8);
        assertArrayEquals(d.transform(0, 0, 0, new double[3]), d.C, 1e-8);

        d.setCentered(false);
        assertArrayEquals(t, d.origCenter, EPS);
    }

    private static void assertStyleKept(AbstractCoDaDisplay d, Method drawCenter) throws Exception {
        BufferedImage img = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        d.paintComponent(g2, 400, 400);
        Stroke stroke = new BasicStroke(1f);
        g2.setStroke(stroke);
        g2.setColor(Color.BLUE);
        drawCenter.setAccessible(true);
        drawCenter.invoke(d, g2);
        assertEquals(stroke, g2.getStroke());
        assertEquals(Color.BLUE, g2.getColor());
        g2.dispose();
    }

    @Test
    void drawingTheCentreKeepsTheStrokeAndColour() throws Exception {
        TernaryPlot2dDisplay d2 = new TernaryPlot2dBuilder(new String[] { "A", "F", "M" }, DATA3).build();
        d2.showCenter(true);
        d2.transformData();
        assertStyleKept(d2, TernaryPlot2dDisplay.class.getDeclaredMethod("drawCenter", Graphics2D.class));

        TernaryPlot3dDisplay d3 = new TernaryPlot3dBuilder(new String[] { "A", "B", "C", "D" }, DATA4).build();
        d3.showCenter(true);
        d3.transformData();
        assertStyleKept(d3, TernaryPlot3dDisplay.class.getDeclaredMethod("drawCenter", Graphics2D.class));
    }
}
