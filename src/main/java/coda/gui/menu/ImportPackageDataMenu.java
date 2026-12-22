package coda.gui.menu;

import coda.DataFrame;
import coda.gui.CoDaPackMain;
import coda.service.RPackageDatasetService;
import coda.service.RPackageDatasetService.Dataset;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;

/** Browse examples on demand, then import one dataset into a new table. */
public final class ImportPackageDataMenu extends CoDaPackDialog {
    private final CoDaPackMain main;
    private final RPackageDatasetService service;
    private final JComboBox<String> packages = new JComboBox<>(RPackageDatasetService.PACKAGES.toArray(String[]::new));
    private final DatasetTable model = new DatasetTable();
    private final JTable datasets = new JTable(model);
    private final JTextField tableName = new JTextField(22);
    private final JLabel status = new JLabel(" ");
    private final JLabel details = new JLabel(" ");
    private final JButton importButton = new JButton("Import");
    private boolean busy;

    public static void open(CoDaPackMain main) {
        if (!CoDaPackMain.R_available || CoDaPackMain.re == null) {
            JOptionPane.showMessageDialog(main, "R is not available."); return;
        }
        if (RBasedGenericMenu_jri.isAnalysisRunning()) {
            JOptionPane.showMessageDialog(main, "Wait for the current R analysis to finish before importing package data."); return;
        }
        try { new ImportPackageDataMenu(main).setVisible(true); }
        catch (IOException error) { JOptionPane.showMessageDialog(main, error.getMessage(), "Import package data", JOptionPane.ERROR_MESSAGE); }
    }

    public ImportPackageDataMenu(CoDaPackMain main) throws IOException {
        super(main, "Import R package datasets");
        this.main = main;
        service = new RPackageDatasetService(CoDaPackMain.re);
        setModalityType(ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel top = new JPanel(); top.add(new JLabel("Package")); top.add(packages);
        datasets.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        datasets.getColumnModel().getColumn(0).setPreferredWidth(150);
        datasets.getColumnModel().getColumn(1).setPreferredWidth(390);
        datasets.getColumnModel().getColumn(2).setPreferredWidth(55);
        datasets.getColumnModel().getColumn(3).setPreferredWidth(65);
        datasets.setRowHeight(Math.max(24, datasets.getRowHeight()));
        JScrollPane scroll = new JScrollPane(datasets); scroll.setPreferredSize(new Dimension(730, 300));
        JPanel bottom = new JPanel(); bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        JPanel name = new JPanel(); name.add(new JLabel("Table name")); name.add(tableName);
        JPanel buttons = new JPanel(); JButton close = new JButton("Close");
        buttons.add(importButton); buttons.add(close);
        bottom.add(details); bottom.add(name); bottom.add(status); bottom.add(buttons);
        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        content.add(top, BorderLayout.NORTH); content.add(scroll, BorderLayout.CENTER); content.add(bottom, BorderLayout.SOUTH);
        setContentPane(content);
        packages.addActionListener(event -> loadCatalog());
        datasets.getSelectionModel().addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) return;
            Dataset selected = selected();
            tableName.setText(selected == null ? "" : selected.name());
            details.setText(selected != null && selected.hasDetectionLimits()
                ? "Water includes its detection limits from mdl; zeros retain their individual limits."
                : selected != null && selected.packageName().equals("zCompositions") && selected.name().equals("mdl")
                ? "This is the limit matrix. Choose Water to import measurements together with their limits."
                : "Observation labels, where present, are retained in a .row_names column.");
            importButton.setEnabled(!busy && selected != null);
        });
        close.addActionListener(event -> dispose());
        importButton.addActionListener(event -> importSelected());
        pack(); setLocationRelativeTo(main);
        loadCatalog();
    }

    private Dataset selected() {
        int row = datasets.getSelectedRow();
        return row < 0 ? null : model.rows.get(row);
    }

    private void setBusy(boolean value, String message) {
        busy = value; packages.setEnabled(!value); datasets.setEnabled(!value); tableName.setEnabled(!value);
        importButton.setEnabled(!value && selected() != null); status.setText(message);
    }

    private void loadCatalog() {
        String packageName = (String) packages.getSelectedItem();
        model.rows = List.of(); model.fireTableDataChanged();
        setBusy(true, "Reading available datasets...");
        new SwingWorker<List<Dataset>, Void>() {
            protected List<Dataset> doInBackground() throws Exception { return service.listDatasets(packageName); }
            protected void done() {
                if (!isDisplayable()) return;
                try {
                    model.rows = get(); model.fireTableDataChanged();
                    setBusy(false, model.rows.size() + " datasets available.");
                    if (!model.rows.isEmpty()) datasets.setRowSelectionInterval(0, 0);
                } catch (Exception error) { showError(error); }
            }
        }.execute();
    }

    private void importSelected() {
        Dataset selected = selected();
        if (busy || selected == null) return;
        String name = tableName.getText().trim();
        if (name.isBlank()) { JOptionPane.showMessageDialog(this, "Enter a table name."); return; }
        if (!main.isDataFrameNameAvailable(name)) {
            JOptionPane.showMessageDialog(this, "A table with this name is already loaded. Choose another name."); return;
        }
        setBusy(true, "Importing " + selected.name() + "...");
        new SwingWorker<DataFrame, Void>() {
            protected DataFrame doInBackground() throws Exception {
                return service.importDataset(selected.packageName(), selected.name(), name);
            }
            protected void done() {
                if (!isDisplayable()) return;
                try { main.addDataFrame(get()); dispose(); }
                catch (Exception error) { showError(error); }
            }
        }.execute();
    }

    private void showError(Exception error) {
        Throwable cause = error instanceof ExecutionException ? error.getCause() : error;
        setBusy(false, "Unable to read package data.");
        JOptionPane.showMessageDialog(this, cause.getMessage(), "Import package data", JOptionPane.ERROR_MESSAGE);
    }

    private static final class DatasetTable extends AbstractTableModel {
        private List<Dataset> rows = List.of();
        private final String[] columns = {"Dataset", "Description", "Rows", "Columns"};
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return columns.length; }
        public String getColumnName(int column) { return columns[column]; }
        public Class<?> getColumnClass(int column) { return column > 1 ? Integer.class : String.class; }
        public Object getValueAt(int row, int column) {
            Dataset data = rows.get(row);
            return switch (column) {
                case 0 -> data.name() + (data.hasDetectionLimits() ? " (+ mdl)" : "");
                case 1 -> data.title(); case 2 -> data.rows(); default -> data.columns();
            };
        }
    }
}
