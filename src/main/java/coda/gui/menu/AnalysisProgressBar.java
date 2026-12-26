package coda.gui.menu;

import javax.swing.JProgressBar;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicProgressBarUI;

/** Busy indicator for R analyses, whose completion percentage is unknown. */
public final class AnalysisProgressBar extends JProgressBar {
    public AnalysisProgressBar() {
        setIndeterminate(true);
    }

    @Override public void updateUI() {
        // Aqua delegates drawing to macOS and can repaint an unchanged native
        // frame while embedded R is busy. Swing advances and paints each frame
        // itself, independently of the native Aqua animation.
        if (UIManager.getLookAndFeel() != null
                && "Aqua".equals(UIManager.getLookAndFeel().getID())) {
            setUI(new BasicProgressBarUI());
        } else {
            super.updateUI();
        }
    }
}
