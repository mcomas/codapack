/**
 *	Copyright 2011-2016 Marc Comas - Santiago Thió
 *
 *	This file is part of CoDaPack.
 *
 *	CoDaPack is free software: you can redistribute it and/or modify
 *	it under the terms of the GNU General Public License as published by
 *	the Free Software Foundation, either version 3 of the License, or
 *	(at your option) any later version.
 *
 *	CoDaPack is distributed in the hope that it will be useful,
 *	but WITHOUT ANY WARRANTY; without even the implied warranty of
 *	MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *	GNU General Public License for more details.
 *
 *	You should have received a copy of the GNU General Public License
 *	along with CoDaPack.  If not, see <http://www.gnu.org/licenses/>.
 */

package coda.gui.utils;

import java.awt.AWTEvent;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.ComponentEvent;

import javax.swing.JOptionPane;
import javax.swing.Timer;

/**
 * Places the windows of CoDaPack on the screen of the main window, so that
 * with several screens no dialog or plot opens on another screen.
 */
public final class WindowPlacement {

    private WindowPlacement() { }

    /**
     * Usable area of a screen: its bounds without task bars and docks.
     */
    public static Rectangle usableBounds(GraphicsConfiguration gc) {
        Rectangle b = new Rectangle(gc.getBounds());
        if (!GraphicsEnvironment.isHeadless()) {
            Insets in = Toolkit.getDefaultToolkit().getScreenInsets(gc);
            b.x += in.left;
            b.y += in.top;
            b.width -= in.left + in.right;
            b.height -= in.top + in.bottom;
        }
        return b;
    }

    /**
     * The screen that contains the point, or the default screen.
     */
    public static GraphicsConfiguration screenAt(Point p) {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        if (p != null) {
            for (GraphicsDevice device : ge.getScreenDevices()) {
                GraphicsConfiguration gc = device.getDefaultConfiguration();
                if (gc.getBounds().contains(p)) return gc;
            }
        }
        return ge.getDefaultScreenDevice().getDefaultConfiguration();
    }

    /**
     * The screen with the largest part of the rectangle.
     */
    public static GraphicsConfiguration screenOf(Rectangle r) {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsConfiguration best = ge.getDefaultScreenDevice().getDefaultConfiguration();
        long bestArea = -1;
        for (GraphicsDevice device : ge.getScreenDevices()) {
            GraphicsConfiguration gc = device.getDefaultConfiguration();
            Rectangle i = gc.getBounds().intersection(r);
            long area = i.isEmpty() ? 0 : (long) i.width * i.height;
            if (area > bestArea) {
                bestArea = area;
                best = gc;
            }
        }
        return best;
    }

    /**
     * The usable area of the screen where the mouse pointer is, used to
     * open the main window on the screen the user is working on.
     */
    public static Rectangle usableBoundsAtPointer() {
        Point p = null;
        if (!GraphicsEnvironment.isHeadless()) {
            PointerInfo pi = MouseInfo.getPointerInfo();
            if (pi != null) p = pi.getLocation();
        }
        return usableBounds(screenAt(p));
    }

    /**
     * Location that centres a rectangle of the given size over the parent
     * rectangle, moved as little as needed to lie inside the screen area.
     */
    public static Point centeredLocation(int width, int height, Rectangle parent, Rectangle screen) {
        int x = parent.x + (parent.width - width) / 2;
        int y = parent.y + (parent.height - height) / 2;
        x = Math.min(x, screen.x + screen.width - width);
        y = Math.min(y, screen.y + screen.height - height);
        x = Math.max(x, screen.x);
        y = Math.max(y, screen.y);
        return new Point(x, y);
    }

    /**
     * Centres the window over the parent window, inside the parent's screen.
     */
    public static void centerOn(Window w, Window parent) {
        if (w == null || parent == null) return;
        Rectangle pb = parent.getBounds();
        Rectangle screen = usableBounds(screenOf(pb));
        w.setLocation(centeredLocation(w.getWidth(), w.getHeight(), pb, screen));
    }

    /** Fits native control sizes without making the window larger than its screen. */
    public static void fitToContents(Window window, Window owner) {
        Dimension current = window.getSize();
        window.pack();
        Rectangle bounds = owner == null ? window.getBounds() : owner.getBounds();
        Rectangle screen = usableBounds(screenOf(bounds));
        window.setSize(Math.min(screen.width, Math.max(current.width, window.getWidth())),
                Math.min(screen.height, Math.max(current.height, window.getHeight())));
    }

    /**
     * Whether the centre of the window lies inside the parent window.
     */
    public static boolean isOver(Rectangle window, Rectangle parent) {
        return parent.contains(window.getCenterX(), window.getCenterY());
    }

    /**
     * Delay before refreshing the frame of a window that has just been shown,
     * long enough for the window manager to report its decorations.
     */
    static final int REFRESH_DELAY_MS = 150;

    /**
     * Resizes the window by one pixel and back. On Linux, Java learns the
     * size of the title bar only after the window is shown, and the window
     * manager can keep a frame taller than the content: the bottom strip is
     * then not painted until the window is resized. Maximized frames are
     * left alone, since resizing them would restore their normal size.
     */
    public static void refreshFrame(final Window w) {
        if (w instanceof Frame
                && (((Frame) w).getExtendedState() & Frame.MAXIMIZED_BOTH) != 0) return;
        Timer grow = new Timer(REFRESH_DELAY_MS, e -> {
            if (!w.isShowing()) return;
            final Dimension size = w.getSize();
            w.setSize(size.width, size.height + 1);
            // Restore in a later event, so that the window manager sees
            // two resizes and redraws the frame.
            Timer restore = new Timer(50, e2 -> {
                w.setSize(size);
                w.validate();
                w.repaint();
            });
            restore.setRepeats(false);
            restore.start();
        });
        grow.setRepeats(false);
        grow.start();
    }

    /**
     * Makes every window of the application open over the main window:
     * message dialogs without a parent are centred on it, and any other
     * window shown with its centre outside the main window is moved over it.
     * The frame of every window is refreshed once it is shown.
     */
    public static void install(final Frame main) {
        JOptionPane.setRootFrame(main);
        AWTEventListener listener = new AWTEventListener() {
            @Override
            public void eventDispatched(AWTEvent event) {
                if (event.getID() != ComponentEvent.COMPONENT_SHOWN) return;
                Object source = event.getSource();
                // Only dialogs and frames: popup menus and tooltips are also
                // windows, and they must stay where Swing puts them.
                if (!(source instanceof Dialog || source instanceof Frame) || source == main) return;
                if (!main.isShowing()) return;
                Window w = (Window) source;
                if (!isOver(w.getBounds(), main.getBounds())) {
                    centerOn(w, main);
                }
                refreshFrame(w);
            }
        };
        Toolkit.getDefaultToolkit().addAWTEventListener(listener, AWTEvent.COMPONENT_EVENT_MASK);
        refreshFrame(main);
    }
}
