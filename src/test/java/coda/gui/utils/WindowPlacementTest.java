package coda.gui.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.awt.Rectangle;

import org.junit.jupiter.api.Test;

/**
 * Checks where windows are placed with two screens side by side: a left
 * screen at x = 0..1919 and a right screen at x = 1920..3839.
 */
class WindowPlacementTest {

    private static final Rectangle LEFT = new Rectangle(0, 0, 1920, 1080);
    private static final Rectangle RIGHT = new Rectangle(1920, 0, 1920, 1080);

    @Test
    void centresOverTheMainWindow() {
        Rectangle main = new Rectangle(2200, 100, 1200, 800);
        Point p = WindowPlacement.centeredLocation(600, 400, main, RIGHT);
        assertEquals(new Point(2500, 300), p);
    }

    @Test
    void staysInsideTheScreenOfTheMainWindow() {
        // Main window near the left edge of the right screen: the dialog,
        // wider than the main window, must not cross to the left screen.
        Rectangle main = new Rectangle(1920, 200, 400, 300);
        Point p = WindowPlacement.centeredLocation(850, 500, main, RIGHT);
        assertEquals(1920, p.x);
        assertTrue(p.y >= 0 && p.y + 500 <= 1080);

        // And near the right edge of the right screen.
        main = new Rectangle(3500, 700, 340, 380);
        p = WindowPlacement.centeredLocation(850, 500, main, RIGHT);
        assertEquals(3840 - 850, p.x);
        assertEquals(1080 - 500, p.y);
    }

    @Test
    void windowLargerThanTheScreenStartsAtItsCorner() {
        Rectangle main = new Rectangle(100, 100, 800, 600);
        Point p = WindowPlacement.centeredLocation(2500, 1500, main, LEFT);
        assertEquals(new Point(0, 0), p);
    }

    @Test
    void detectsWindowsOutsideTheMainWindow() {
        Rectangle main = new Rectangle(2200, 100, 1200, 800);
        assertTrue(WindowPlacement.isOver(new Rectangle(2500, 300, 600, 400), main));
        // A dialog centred on the left screen is not over the main window.
        assertFalse(WindowPlacement.isOver(new Rectangle(660, 340, 600, 400), main));
    }
}
