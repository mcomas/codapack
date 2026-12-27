package coda.gui.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import coda.DataFrame;
import coda.gui.utils.DataSelector1to1;
import coda.gui.utils.DataSelector1to2;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AnalysisDialogLayoutTest {
    private static class Form {
        final JPanel root = new JPanel(new BorderLayout());
        final JScrollPane body;

        Form() {
            this(false);
        }

        Form(boolean twoBlocks) {
            DataFrame data = new DataFrame();
            data.addData("A", new double[] { 1, 2 });
            data.addData("B", new double[] { 3, 4 });
            Component selector = twoBlocks
                    ? new DataSelector1to2(data, true, DataSelector1to1.ONLY_NUMERIC)
                    : new DataSelector1to1(data, true);
            JPanel options = AnalysisDialogLayout.optionsPanel();
            options.add(new JLabel("Defined partition:"));
            options.add(new JScrollPane(new JTextArea(8, 18)));
            JPanel partitionButtons = new JPanel(new GridBagLayout());
            GridBagConstraints constraints = new GridBagConstraints();
            partitionButtons.add(new JButton("Default Partition"), constraints);
            constraints.gridx = 1;
            partitionButtons.add(new JButton("Define Manually"), constraints);
            options.add(partitionButtons);
            JPanel codeRow = new JPanel(new FlowLayout());
            codeRow.add(new JButton("R code"));
            codeRow.setMaximumSize(new Dimension(1000, 32));
            options.add(codeRow);
            AnalysisDialogLayout.prepareOptions(options);
            body = AnalysisDialogLayout.body(selector, options);
            root.add(body, BorderLayout.CENTER);
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            for (String action : List.of("Accept", "Cancel", "Help")) {
                actions.add(new JButton(action));
            }
            root.add(actions, BorderLayout.SOUTH);
        }

        void fit(Dimension screen) {
            root.setSize(AnalysisDialogLayout.boundedSize(root.getPreferredSize(),
                    new Dimension(850, 500), screen));
            layout(root);
        }
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) layout(container);
        }
    }

    private static List<JButton> buttons(Container parent) {
        List<JButton> result = new ArrayList<>();
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton button && button.getText() != null
                    && !button.getText().isEmpty()) result.add(button);
            if (child instanceof Container container) result.addAll(buttons(container));
        }
        return result;
    }

    @ParameterizedTest
    @ValueSource(floats = { 12f, 20f, 22.5f, 26.667f })
    void operationButtonsFitWithNormalAndEnlargedFonts(float size) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Map<String, Object> previous = new LinkedHashMap<>();
            Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 12).deriveFont(size);
            for (String key : List.of("List.font", "Button.font", "Label.font", "ComboBox.font",
                    "TextArea.font", "TitledBorder.font")) {
                previous.put(key, UIManager.get(key));
                UIManager.put(key, font);
            }
            try {
                for (boolean twoBlocks : new boolean[] { false, true }) {
                    Form form = new Form(twoBlocks);
                    form.fit(new Dimension(2560, 1440));
                    Rectangle bounds = new Rectangle(form.root.getSize());
                    List<JButton> controls = buttons(form.root);
                    assertTrue(controls.stream().anyMatch(button -> "Reset".equals(button.getText())));
                    for (JButton button : controls) {
                        String label = button.getText();
                        assertTrue(button.getWidth() >= button.getPreferredSize().width, label + " is too narrow");
                        assertTrue(button.getHeight() >= button.getPreferredSize().height, label + " is too short");
                        Rectangle location = SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), form.root);
                        assertTrue(bounds.contains(location), label + " is outside the dialog");
                        assertTrue(button.getVisibleRect().contains(new Rectangle(button.getSize())), label + " is clipped");
                    }
                }
            } finally {
                previous.forEach(UIManager::put);
            }
        });
    }

    @Test
    void singleLineOptionsKeepTheirHeightAtTheTop() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel options = AnalysisDialogLayout.optionsPanel();
            JLabel label = new JLabel("Predictive level");
            JTextField field = new JTextField("0.90 0.95 0.99", 14);
            JComboBox<String> combo = new JComboBox<>(new String[] { "a", "b" });
            options.add(label);
            options.add(field);
            options.add(combo);
            AnalysisDialogLayout.prepareOptions(options);
            options.setSize(300, 500);
            layout(options);
            assertEquals(field.getPreferredSize().height, field.getHeight());
            assertEquals(combo.getPreferredSize().height, combo.getHeight());
            assertEquals(label.getY() + label.getHeight(), field.getY());
            assertTrue(combo.getY() + combo.getHeight() < 150);
        });
    }

    @Test
    void selectorTakesTheSpaceOfEmptyOptions() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel options = AnalysisDialogLayout.optionsPanel();
            options.add(Box.createRigidArea(new Dimension(15, 15)));
            options.add(Box.createVerticalGlue());
            JPanel selector = new JPanel();
            JScrollPane body = AnalysisDialogLayout.body(selector, options);
            AnalysisDialogLayout.prepareOptions(options);
            body.setSize(800, 400);
            layout(body);
            assertFalse(options.isVisible());
            // Only the margins of the content are left.
            assertEquals(800 - 16, selector.getWidth());

            // Dialogs are reused, so options added later have to appear.
            options.add(new JCheckBox("Robust"));
            AnalysisDialogLayout.prepareOptions(options);
            layout(body);
            assertTrue(options.isVisible());
            assertTrue(selector.getWidth() < 800 - 16);
        });
    }

    @Test
    void smallerScreensCanScrollTheFormWhileKeepingActionsVisible() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Form form = new Form();
            form.fit(new Dimension(640, 400));
            assertTrue(form.root.getWidth() <= 640 && form.root.getHeight() <= 400);
            assertTrue(form.body.getHorizontalScrollBar().isVisible());
            Dimension content = form.body.getViewport().getViewSize();
            Dimension preferred = form.body.getViewport().getView().getPreferredSize();
            assertTrue(content.width >= preferred.width && content.height >= preferred.height);
            for (JButton button : buttons((Container)form.root.getComponent(1))) {
                assertTrue(button.getVisibleRect().contains(new Rectangle(button.getSize())));
            }
        });
    }
}
