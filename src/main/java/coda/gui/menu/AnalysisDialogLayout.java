package coda.gui.menu;

import coda.gui.utils.WindowPlacement;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Window;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;

/** Sizes analysis dialogs from their controls, with scrolling on smaller screens. */
final class AnalysisDialogLayout {
    private AnalysisDialogLayout() { }

    static JPanel optionsPanel() {
        JPanel options = new JPanel();
        options.setLayout(new BoxLayout(options, BoxLayout.PAGE_AXIS));
        options.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Options"),
                BorderFactory.createEmptyBorder(6, 6, 6, 6)));
        return options;
    }

    static JScrollPane body(Component selector, JPanel options) {
        JPanel content = new JPanel(new BorderLayout(12, 0));
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        if (selector != null) content.add(selector, BorderLayout.CENTER);
        content.add(options, BorderLayout.EAST);
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        scroll.getHorizontalScrollBar().setUnitIncrement(20);
        return scroll;
    }

    static void prepareOptions(JPanel options) {
        for (Component child : options.getComponents()) {
            if (child instanceof JComponent component) {
                component.setAlignmentX(Component.LEFT_ALIGNMENT);
            }
        }
        allowControlHeights(options);
        keepSingleLineHeights(options);
        // Hidden, the selector takes its space.
        options.setVisible(hasControls(options));
    }

    /** Dialogs without options may still contain the struts and glue around them. */
    private static boolean hasControls(JPanel options) {
        for (Component child : options.getComponents()) {
            if (!(child instanceof Box.Filler)) return true;
        }
        return false;
    }

    /** BoxLayout would otherwise stretch fields to fill the height of the dialog. */
    private static void keepSingleLineHeights(Container container) {
        boolean stretches = container.getLayout() instanceof BoxLayout;
        for (Component child : container.getComponents()) {
            if (child instanceof JTextField || child instanceof JComboBox) {
                if (stretches) {
                    child.setMaximumSize(new Dimension(child.getMaximumSize().width,
                            child.getPreferredSize().height));
                }
            } else if (child instanceof Container nested) {
                keepSingleLineHeights(nested);
            }
        }
    }

    private static void allowControlHeights(Component component) {
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) allowControlHeights(child);
        }
        // Some option rows have a legacy 32-pixel cap, smaller than their
        // buttons at enlarged desktop font sizes.
        if (component.isMaximumSizeSet()) {
            Dimension preferred = component.getPreferredSize();
            Dimension maximum = component.getMaximumSize();
            if (maximum.width < preferred.width || maximum.height < preferred.height) {
                component.setMaximumSize(new Dimension(Math.max(maximum.width, preferred.width),
                        Math.max(maximum.height, preferred.height)));
            }
        }
    }

    static Dimension boundedSize(Dimension preferred, Dimension current, Dimension screen) {
        return new Dimension(Math.min(screen.width, Math.max(current.width, preferred.width)),
                Math.min(screen.height, Math.max(current.height, preferred.height)));
    }

    static void fit(JDialog dialog, Window owner, JPanel options) {
        prepareOptions(options);
        // Subclasses have finished adding controls by the time the dialog opens.
        WindowPlacement.fitToContents(dialog, owner);
    }
}
