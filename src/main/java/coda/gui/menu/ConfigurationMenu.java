package coda.gui.menu;

import coda.gui.CoDaPackConf;
import coda.gui.CoDaPackMain;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import javax.swing.*;

/** General settings and the optional, separately stored user methods. */
public class ConfigurationMenu extends CoDaPackDialog {
    private static final long serialVersionUID = 1L;
    private final CoDaPackMain window;
    private final JTextField decimal = new JTextField(12);
    private final JTextField output = new JTextField(12);
    private final JTextField table = new JTextField(12);
    private final JTextField export = new JTextField(12);
    private final JTextField closure = new JTextField(12);
    private final JCheckBox testing = new JCheckBox("Show features under development");
    private final JCheckBox updateChecks = new JCheckBox("Check for updates at startup");
    private final JTextField extensionsFolder = new JTextField(32);
    private final JLabel extensionStatus = new JLabel();

    public ConfigurationMenu(CoDaPackMain window) {
        super(window, "Configuration Menu");
        this.window = window;
        decimal.setText(String.valueOf(CoDaPackConf.getDecimalFormat()));
        output.setText(CoDaPackConf.decimalOutputFormat);
        table.setText(CoDaPackConf.decimalTableFormat);
        export.setText(CoDaPackConf.decimalExportFormat);
        closure.setText(CoDaPackConf.closureTo);
        testing.setSelected(CoDaPackConf.testing);
        updateChecks.setSelected(CoDaPackConf.checkUpdatesAtStartup);
        extensionsFolder.setText(CoDaPackConf.userExtensionsFolder);
        JPanel fields = new JPanel(new GridBagLayout());
        String[] labels = {"Decimal character", "Output format", "Table format", "Export format", "Closure to"};
        JTextField[] values = {decimal, output, table, export, closure};
        for (int i = 0; i < labels.length; i++) {
            GridBagConstraints c = constraints(0, i);
            fields.add(new JLabel(labels[i]), c);
            fields.add(values[i], constraints(1, i));
        }
        GridBagConstraints c = constraints(0, labels.length);
        c.gridwidth = 2;
        fields.add(testing, c);
        c = constraints(0, labels.length + 1); c.gridwidth = 2;
        fields.add(updateChecks, c);

        JPanel user = new JPanel(new GridBagLayout());
        user.setBorder(BorderFactory.createTitledBorder("User methods"));
        c = constraints(0, 0); c.gridwidth = 4;
        user.add(new JLabel("Choose one folder for your menu, R scripts and help pages."), c);
        c = constraints(0, 1);
        user.add(new JLabel("Extensions folder"), c);
        c = constraints(1, 1); c.gridwidth = 2; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
        user.add(extensionsFolder, c);
        JButton choose = new JButton("Choose folder...");
        choose.addActionListener(event -> chooseFolder());
        user.add(choose, constraints(3, 1));
        JButton open = new JButton("Open folder");
        open.addActionListener(event -> openFolder());
        user.add(open, constraints(1, 2));
        JButton reload = new JButton("Reload extensions");
        reload.addActionListener(event -> {
            try { applyExtensionFolder(true); }
            catch (Exception error) { showError(error); }
        });
        user.add(reload, constraints(2, 2));
        c = constraints(0, 3); c.gridwidth = 4;
        user.add(new JLabel("An empty folder receives a working example. Leave blank to disable user methods."), c);
        c = constraints(0, 4); c.gridwidth = 4;
        user.add(extensionStatus, c);
        updateExtensionStatus();

        JPanel centre = new JPanel(new BorderLayout(8, 12));
        centre.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        centre.add(fields, BorderLayout.NORTH);
        centre.add(user, BorderLayout.CENTER);
        JPanel buttons = new JPanel();
        JButton apply = new JButton("Apply");
        apply.addActionListener(event -> { if (applySettings()) setVisible(false); });
        JButton save = new JButton("Save as default");
        save.addActionListener(event -> { if (applySettings()) CoDaPackConf.saveConfiguration(); });
        JButton close = new JButton("Close");
        close.addActionListener(event -> setVisible(false));
        buttons.add(apply); buttons.add(save); buttons.add(close);
        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(centre, BorderLayout.CENTER);
        getContentPane().add(buttons, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(window);
    }

    private static GridBagConstraints constraints(int x, int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x; c.gridy = y;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(5, 6, 5, 6);
        return c;
    }

    private void chooseFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("User extensions folder");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        if (!extensionsFolder.getText().isBlank()) chooser.setSelectedFile(Path.of(extensionsFolder.getText()).toFile());
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            extensionsFolder.setText(chooser.getSelectedFile().getAbsolutePath());
    }

    private void openFolder() {
        try {
            if (extensionsFolder.getText().isBlank()) throw new IllegalArgumentException("Choose and apply an extensions folder first.");
            Path folder = Path.of(extensionsFolder.getText());
            if (!Files.isDirectory(folder)) throw new IllegalArgumentException("Apply the folder before opening it.");
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
                throw new IllegalArgumentException("Opening folders is not supported on this desktop.");
            Desktop.getDesktop().open(folder.toFile());
        } catch (Exception error) { showError(error); }
    }

    private void applyExtensionFolder(boolean force) throws Exception {
        String selected = extensionsFolder.getText().isBlank() ? ""
            : Path.of(extensionsFolder.getText().trim()).toAbsolutePath().normalize().toString();
        if (force || !selected.equals(CoDaPackMain.jMenuBar.getLoadedExtensionsFolder())
                || !selected.equals(CoDaPackConf.userExtensionsFolder))
            CoDaPackMain.jMenuBar.reloadUserExtensions(selected);
        extensionsFolder.setText(selected);
        updateExtensionStatus();
    }

    private void updateExtensionStatus() {
        String loaded = CoDaPackMain.jMenuBar.getLoadedExtensionsFolder();
        extensionStatus.setText(loaded.isBlank() ? "Installed methods only." : "User methods are loaded.");
        extensionStatus.setToolTipText(loaded);
    }

    private boolean applySettings() {
        try {
            if (decimal.getText().length() != 1) throw new IllegalArgumentException("Enter one decimal character.");
            new DecimalFormat(table.getText());
            new DecimalFormat(output.getText());
            new DecimalFormat(export.getText());
            double sum = Double.parseDouble(closure.getText());
            if (!Double.isFinite(sum) || sum <= 0) throw new IllegalArgumentException("The closure constant must be positive and finite.");
            applyExtensionFolder(false);
            if (updateChecks.isSelected() != CoDaPackConf.checkUpdatesAtStartup)
                CoDaPackConf.saveUpdatePreference(updateChecks.isSelected());
            CoDaPackConf.setDecimalTableFormat(table.getText());
            CoDaPackConf.setDecimalFormat(decimal.getText().charAt(0));
            CoDaPackConf.setDecimalOutputFormat(output.getText());
            CoDaPackConf.setDecimalExportFormat(export.getText());
            CoDaPackConf.setClosureTo(closure.getText());
            if (testing.isSelected() != CoDaPackConf.testing) {
                CoDaPackConf.setTesting(testing.isSelected());
                CoDaPackConf.saveTestingPreference();
                CoDaPackMain.jMenuBar.setTestingVisible(CoDaPackConf.testing);
            }
            CoDaPackMain.tablePanel.updateUI();
            return true;
        } catch (Exception error) { showError(error); return false; }
    }

    private void showError(Exception error) {
        JOptionPane.showMessageDialog(this, error.getMessage(), "Configuration", JOptionPane.ERROR_MESSAGE);
    }
}
