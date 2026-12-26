package coda.gui.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JProgressBar;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicProgressBarUI;
import javax.swing.plaf.metal.MetalLookAndFeel;
import org.junit.jupiter.api.Test;

class AnalysisProgressBarTest {
    @Test
    void aquaUsesSwingFramesThatActuallyAdvance() throws Exception {
        LookAndFeel previous = UIManager.getLookAndFeel();
        AnalysisProgressBar[] bar = new AnalysisProgressBar[1];
        Timer[] observer = new Timer[1];
        CountDownLatch animated = new CountDownLatch(1);
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new MetalLookAndFeel() {
                        @Override public String getID() { return "Aqua"; }
                    });
                    bar[0] = new AnalysisProgressBar();
                    bar[0].updateUI();
                    assertEquals(BasicProgressBarUI.class, bar[0].getUI().getClass());
                    assertTrue(bar[0].isIndeterminate());
                    bar[0].setSize(240, 24);
                    bar[0].addNotify();
                    int first = AnalysisProgressSmoke.fingerprint(bar[0]);
                    observer[0] = new Timer(40, event -> {
                        if (first != AnalysisProgressSmoke.fingerprint(bar[0])) animated.countDown();
                    });
                    observer[0].start();
                } catch (Exception error) { throw new RuntimeException(error); }
            });
            assertTrue(animated.await(5, TimeUnit.SECONDS), "Busy indicator painted the same frame throughout");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (observer[0] != null) observer[0].stop();
                if (bar[0] != null) bar[0].removeNotify();
                try { UIManager.setLookAndFeel(previous); }
                catch (Exception error) { throw new RuntimeException(error); }
            });
        }
    }

    @Test
    void otherThemesKeepTheirProgressBarStyle() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            LookAndFeel previous = UIManager.getLookAndFeel();
            try {
                UIManager.setLookAndFeel(new MetalLookAndFeel());
                AnalysisProgressBar bar = new AnalysisProgressBar();
                assertEquals(new JProgressBar().getUI().getClass(), bar.getUI().getClass());
                assertTrue(bar.isIndeterminate());
            } catch (Exception error) { throw new RuntimeException(error); }
            finally {
                try { UIManager.setLookAndFeel(previous); }
                catch (Exception error) { throw new RuntimeException(error); }
            }
        });
    }
}
