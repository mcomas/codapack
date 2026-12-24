package coda.gui.menu;

import coda.DataFrame;
import coda.gui.CoDaPackMain;
import coda.gui.utils.DataSelector1to1;
import coda.gui.utils.WindowPlacement;
import coda.service.CalculateVariablesService;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

/** Creates one or more numeric or categorical variables from an R expression. */
public class CalculateNewVarMenu extends AbstractMenuDialog {
    public static final long serialVersionUID = 1L;
    private static final String yamlUrl = "Data.Manipulte.Calculate new Variable.yaml";
    private static final String helpTitle = "Calculate new Variables Help Menu";

    public CalculateNewVarMenu(CoDaPackMain mainApp) {
        super(mainApp, "Calculate new Variables", new DataSelector1to1(
                mainApp.getActiveDataFrame(), false, DataSelector1to1.ALL_VARIABLES));
        setHelpMenuConfiguration(yamlUrl, helpTitle);
    }

    @Override public void acceptButtonActionPerformed() {
        String[] selected = ds.getSelectedData();
        if (selected.length == 0) {
            JOptionPane.showMessageDialog(this, "Select at least one variable.");
            return;
        }
        if (CoDaPackMain.re == null) {
            JOptionPane.showMessageDialog(this, "R is not available.");
            return;
        }
        if (RBasedGenericMenu_jri.isAnalysisRunning()) {
            JOptionPane.showMessageDialog(this, "Wait for the current R analysis to finish before calculating variables.");
            return;
        }
        try {
            new CalculationDialog(mainApplication.getActiveDataFrame(), selected,
                    new CalculateVariablesService(CoDaPackMain.re)).setVisible(true);
        } catch (IOException error) {
            JOptionPane.showMessageDialog(this, error.getMessage(), "Calculate variables", JOptionPane.ERROR_MESSAGE);
        }
    }

    private final class CalculationDialog extends JDialog {
        private final DataFrame frame;
        private final String[] selected;
        private final CalculateVariablesService service;
        private final JTextArea expression = new JTextArea(5, 44);
        private final JTextField names = new JTextField(32);
        private final JButton calculate = new JButton("Calculate");
        private final JButton cancel = new JButton("Cancel");
        private final JLabel status = new JLabel(" ");
        private boolean busy;

        CalculationDialog(DataFrame frame, String[] selected, CalculateVariablesService service) {
            super(CalculateNewVarMenu.this, "Calculate new Variables", ModalityType.APPLICATION_MODAL);
            this.frame = frame;
            this.selected = selected.clone();
            this.service = service;
            setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
            Font font = new JLabel().getFont();
            expression.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12).deriveFont(font.getSize2D()));
            expression.setTabSize(4);
            expression.getAccessibleContext().setAccessibleName("R expression");
            names.getAccessibleContext().setAccessibleName("New variable names, separated by commas");

            JTextArea instructions = new JTextArea("Use original variable names or x1 to x" + selected.length
                    + ". Use backticks for names with spaces. data[[\"name\"]] always accesses the original name.\n"
                    + "Return a vector, data.frame or list. Enter all output names below; result names are ignored.", 3, 44);
            instructions.setEditable(false);
            instructions.setFocusable(false);
            instructions.setLineWrap(true);
            instructions.setWrapStyleWord(true);
            instructions.setFont(font);
            instructions.setOpaque(false);
            Object[][] bindings = new Object[selected.length][3];
            for (int i = 0; i < selected.length; i++) {
                bindings[i] = new Object[] { "x" + (i + 1), selected[i],
                        frame.get(selected[i]).isNumeric() ? "Numeric" : "Categorical" };
            }
            JTable mapping = new JTable(new DefaultTableModel(bindings, new String[] { "Alias", "Variable", "Type" }) {
                @Override public boolean isCellEditable(int row, int column) { return false; }
            });
            mapping.setFont(font);
            mapping.getTableHeader().setFont(font);
            int unit = expression.getFontMetrics(expression.getFont()).charWidth('m');
            mapping.getColumnModel().getColumn(0).setPreferredWidth(6 * unit);
            mapping.getColumnModel().getColumn(1).setPreferredWidth(26 * unit);
            mapping.getColumnModel().getColumn(2).setPreferredWidth(12 * unit);
            mapping.setRowHeight(Math.max(mapping.getRowHeight(), mapping.getFontMetrics(mapping.getFont()).getHeight() + 4));
            mapping.getTableHeader().setReorderingAllowed(false);
            mapping.setFillsViewportHeight(true);
            int width = expression.getFontMetrics(expression.getFont()).charWidth('m') * 44;
            mapping.setPreferredScrollableViewportSize(new Dimension(width, mapping.getRowHeight() * Math.min(6, selected.length)));

            JPanel form = new JPanel(new GridBagLayout());
            form.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0; c.gridy = 0; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
            c.anchor = GridBagConstraints.WEST; c.insets = new Insets(4, 4, 4, 4);
            form.add(instructions, c);
            c.gridy++; form.add(new JScrollPane(mapping), c);
            c.gridy++; form.add(new JLabel("R expression:"), c);
            c.gridy++; c.weighty = 1; c.fill = GridBagConstraints.BOTH;
            form.add(new JScrollPane(expression), c);
            c.gridy++; c.weighty = 0; c.fill = GridBagConstraints.HORIZONTAL;
            form.add(new JLabel("New variable names (comma-separated, in output order):"), c);
            c.gridy++; form.add(names, c);
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            actions.add(calculate); actions.add(cancel);
            JPanel bottom = new JPanel(new BorderLayout());
            bottom.setBorder(BorderFactory.createEmptyBorder(0, 12, 4, 8));
            bottom.add(status, BorderLayout.CENTER); bottom.add(actions, BorderLayout.SOUTH);
            JPanel content = new JPanel(new BorderLayout());
            JScrollPane scroll = new JScrollPane(form);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            content.add(scroll, BorderLayout.CENTER); content.add(bottom, BorderLayout.SOUTH);
            setContentPane(content);
            calculate.addActionListener(event -> calculate());
            cancel.addActionListener(event -> close());
            addWindowListener(new WindowAdapter() {
                @Override public void windowClosing(WindowEvent event) { close(); }
            });
            getRootPane().setDefaultButton(calculate);
            getRootPane().registerKeyboardAction(event -> close(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                    JComponent.WHEN_IN_FOCUSED_WINDOW);
            WindowPlacement.fitToContents(this, CalculateNewVarMenu.this);
            WindowPlacement.centerOn(this, CalculateNewVarMenu.this);
        }

        private void close() { if (!busy) dispose(); }

        private void setBusy(boolean value) {
            busy = value;
            expression.setEditable(!value); names.setEditable(!value);
            calculate.setEnabled(!value); cancel.setEnabled(!value);
            status.setText(value ? "Calculating..." : " ");
        }

        private void calculate() {
            if (busy) return;
            String code = expression.getText();
            String outputNames = names.getText();
            try {
                CalculateVariablesService.parseNames(outputNames, frame);
                if (code.isBlank()) throw new IOException("Enter an R expression.");
                if (RBasedGenericMenu_jri.isAnalysisRunning())
                    throw new IOException("Wait for the current R analysis to finish.");
            } catch (IOException error) { showError(error); return; }
            setBusy(true);
            new SwingWorker<CalculateVariablesService.Result, Void>() {
                @Override protected CalculateVariablesService.Result doInBackground() throws Exception {
                    return service.calculate(frame, selected, code, outputNames);
                }
                @Override protected void done() {
                    try {
                        CalculateVariablesService.Result result = get();
                        if (mainApplication.getActiveDataFrame() != frame)
                            throw new IOException("The active table changed. Run the calculation again.");
                        result.addTo(frame);
                        mainApplication.updateDataFrame(frame);
                        dispose();
                        CalculateNewVarMenu.this.setVisible(false);
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt(); setBusy(false); showError(error);
                    } catch (ExecutionException error) {
                        setBusy(false); showError(error.getCause());
                    } catch (IOException error) {
                        setBusy(false); showError(error);
                    }
                }
            }.execute();
        }

        private void showError(Throwable error) {
            JTextArea message = new JTextArea(error.getMessage() == null ? error.toString() : error.getMessage(), 4, 48);
            message.setFont(new JLabel().getFont());
            int screenWidth = WindowPlacement.usableBounds(WindowPlacement.screenOf(getBounds())).width;
            int unit = Math.max(1, message.getFontMetrics(message.getFont()).charWidth('m'));
            message.setColumns(Math.max(16, Math.min(48, (int)(screenWidth * 0.7 / unit))));
            message.setEditable(false); message.setLineWrap(true); message.setWrapStyleWord(true);
            JOptionPane.showMessageDialog(this, new JScrollPane(message), "Calculate variables", JOptionPane.ERROR_MESSAGE);
        }
    }
}
