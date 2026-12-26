package coda.gui;

import coda.DataFrame;
import coda.Variable;
import coda.Zero;
import coda.gui.menu.ImportPackageDataMenu;
import coda.service.RIntegrationService;
import coda.service.RMatrixTransferService;
import coda.service.RPackageDatasetService;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import javafx.application.Platform;
import javafx.scene.text.Font;
import org.rosuda.JRI.REXP;

/** Optional integration checks requiring R/JRI and a graphical desktop. */
public final class PackageDatasetsGuiSmoke {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static <T> T find(Container owner, Class<T> type, String label) {
        for (Component child : owner.getComponents()) {
            if (type.isInstance(child) && (label == null || child instanceof AbstractButton button && label.equals(button.getText())))
                return type.cast(child);
            if (child instanceof Container container) {
                T result = find(container, type, label); if (result != null) return result;
            }
        }
        return null;
    }
    private static String reference(String pkg, String name, String expression) {
        return "local({e <- new.env(); utils::data(list=" + REXP.quoteString(name) + ",package="
            + REXP.quoteString(pkg) + ",envir=e); d <- as.data.frame(get(" + REXP.quoteString(name) + ",e), optional=TRUE); if(is.null(names(d))) names(d) <- paste0(\"V\",seq_len(ncol(d))); " + expression + "})";
    }
    private static int checkWater(DataFrame data) {
        require(data.getMaxVariableLength() == 100 && data.size() == 4, "Water dimensions changed");
        double[][] expected = CoDaPackMain.re.eval(reference("zCompositions", "mdl", "as.matrix(d)")).asDoubleMatrix();
        double[][] actual = data.getDetectionLevel(data.getNames().toArray(String[]::new));
        int zeros = 0;
        for (int j = 0; j < actual.length; j++) for (int i = 0; i < actual[j].length; i++) {
            require(actual[j][i] == expected[i][j], "Water detection limit mismatch at " + i + "," + j);
            if (expected[i][j] > 0) {
                require(data.get(data.getNames().get(j)).get(i) instanceof Zero, "A censored value is not a zero"); zeros++;
            }
        }
        require(zeros == 29, "Missing Water detection limits"); return zeros;
    }

    public static void main(String[] args) throws Exception {
        AtomicReference<Throwable> asynchronousFailure = new AtomicReference<>();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            asynchronousFailure.compareAndSet(null, error);
            error.printStackTrace();
        });
        Thread watchdog = new Thread(() -> {
            try { Thread.sleep(45000); } catch (InterruptedException ignored) { return; }
            System.err.println("Timed out waiting for package import GUI"); System.exit(2);
        });
        watchdog.setDaemon(true); watchdog.start();
        try {
            // This test disposes its last window before creating the no-R window.
            // Keep the toolkit alive until all queued scene work has completed.
            Platform.startup(() -> Platform.setImplicitExit(false));
            execute(Path.of(args[0]), Path.of(args[1]));
            checkOutputPanel();
            if (asynchronousFailure.get() != null)
                throw new AssertionError("Asynchronous GUI initialization failed", asynchronousFailure.get());
            System.out.println("PASS: JavaFX fonts and output scenes initialized without asynchronous errors.");
            System.exit(0);
        }
        catch (Throwable error) { error.printStackTrace(); System.exit(1); }
    }

    private static void checkOutputPanel() throws Exception {
        FutureTask<Void> check = new FutureTask<>(() -> {
            require(Font.getDefault() != null, "JavaFX default font is unavailable");
            var scene = CoDaPackMain.outputPanel.getScene();
            require(scene != null, "JavaFX output scene was not initialized");
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            return null;
        });
        Platform.runLater(check);
        check.get(10, TimeUnit.SECONDS);
    }

    private static void execute(Path install, Path work) throws Exception {
        Files.createDirectories(work);
        CoDaPackConf.codapack_menu_yaml = install.resolve("codapack_structure.yaml").toString();
        CoDaPackConf.rScriptPath = install.resolve("Rscripts").toString();
        CoDaPackConf.helpPath = install.resolve("Help").toString();
        CoDaPackConf.configurationFile = work.resolve(".codapack").toString();
        CoDaPackConf.userExtensionsFolder = "";
        CoDaPackMain.R_available = RIntegrationService.isRAvailable();
        require(CoDaPackMain.R_available, "R/JRI is unavailable");
        CoDaPackMain.re = RIntegrationService.initializeEngine(new String[]{"--vanilla", "--no-save"});
        var engine = CoDaPackMain.re;
        coda.service.CalculateVariablesSmoke.run(engine);
        coda.gui.menu.AnalysisProgressSmoke.run(engine, work);
        engine.eval("{X <- matrix(999,1,1); GROUP <- 'keep'; cdp_res <- list(sentinel=TRUE)}");
        String[] before = engine.eval("ls(all.names=TRUE)").asStringArray();
        String[] attached = engine.eval("search()").asStringArray();
        var service = new RPackageDatasetService(engine);
        int count = 0;
        for (String pkg : RPackageDatasetService.PACKAGES) {
            var available = service.listDatasets(pkg);
            require(!available.isEmpty(), "No datasets in " + pkg);
            for (var dataset : available) {
                DataFrame imported = service.importDataset(pkg, dataset.name(), dataset.name());
                require(imported.getMaxVariableLength() == dataset.rows() && imported.size() == dataset.columns(), "Catalog dimensions differ");
                String[] columns = engine.eval(reference(pkg, dataset.name(), "colnames(d)")).asStringArray();
                for (String name : columns) {
                    Variable column = imported.get(name);
                    require(column != null, "Missing column " + name);
                    String select = "d[[" + REXP.quoteString(name) + "]]";
                    if (column.isNumeric()) {
                        double[] expected = engine.eval(reference(pkg, dataset.name(), "as.double(" + select + ")")).asDoubleArray();
                        double[] values = column.getNumericalData();
                        require(Arrays.equals(expected, values), "Numeric values changed in " + dataset.name() + "/" + name);
                    } else {
                        String[] expected = engine.eval(reference(pkg, dataset.name(), "v <- as.character(" + select + "); v[is.na(v)] <- 'na'; v")).asStringArray();
                        require(Arrays.equals(expected, column.getTextData()), "Category labels changed in " + dataset.name() + "/" + name);
                    }
                }
                if (dataset.hasDetectionLimits()) {
                    checkWater(imported); checkWater(DataFrame.createFromJSON(imported.toJSON()));
                }
                if (imported.containsKey(".row_names"))
                    require(Arrays.equals(engine.eval(reference(pkg, dataset.name(), "rownames(d)")).asStringArray(), imported.get(".row_names").getTextData()),
                        "Observation labels changed");
                count++;
            }
        }
        require(Arrays.equals(before, engine.eval("ls(all.names=TRUE)").asStringArray()), "Import polluted the R workspace");
        require(Arrays.equals(attached, engine.eval("search()").asStringArray()), "Import attached R packages");
        require(engine.eval("as.integer(X[1]==999 && GROUP=='keep' && isTRUE(cdp_res$sentinel))").asInt() == 1, "Import changed analysis inputs/results");
        try { service.importDataset("zCompositions", "not_a_dataset", "bad"); throw new AssertionError("Unknown dataset accepted"); }
        catch (java.io.IOException expected) { require(expected.getMessage().contains("not_a_dataset"), "Unclear dataset error"); }
        System.out.println("PASS: " + count + " datasets agree with the installed R packages; labels, missing values and Water limits survive import.");

        AtomicReference<CoDaPackMain> app = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                var main = new CoDaPackMain(); main.setSize(1000,700); main.setVisible(true); app.set(main);
                require(CoDaPackMain.jMenuBar.itemImportPackages.isEnabled(), "Package menu is disabled with R");
                Timer timer = new Timer(75, null);
                int[] state = {0};
                timer.addActionListener(event -> {
                    try {
                        for (Window window : Window.getWindows()) {
                            if (!(window instanceof ImportPackageDataMenu dialog) || !dialog.isVisible()) continue;
                            JComboBox<?> packages = find(dialog, JComboBox.class, null);
                            JTable table = find(dialog, JTable.class, null);
                            if (!packages.isEnabled()) continue;
                            if (state[0] == 0) {
                                require(table.getRowCount() == service.listDatasets("coda.base").size(), "Initial catalog is incomplete");
                                packages.setSelectedIndex(1); state[0] = 1; return;
                            }
                            if (state[0] == 1) {
                                for (int row = 0; row < table.getRowCount(); row++)
                                    if ("Water".equals(table.getValueAt(row,0))) {
                                        table.setRowSelectionInterval(row,row); state[0] = 2; return;
                                    }
                                throw new AssertionError("Water dataset is absent from the selector");
                            }
                            if (state[0] == 2) {
                                var image = new java.awt.image.BufferedImage(dialog.getWidth(),dialog.getHeight(),java.awt.image.BufferedImage.TYPE_INT_RGB);
                                var graphics = image.createGraphics(); dialog.paint(graphics); graphics.dispose();
                                javax.imageio.ImageIO.write(image,"png",work.resolve("package-datasets.png").toFile());
                                find(dialog,JButton.class,"Import").doClick(); state[0] = 3; return;
                            }
                        }
                    } catch (Throwable error) { error.printStackTrace(); System.exit(1); }
                });
                timer.start(); main.eventCoDaPack(CoDaPackMain.jMenuBar.ITEM_IMPORT_PACKAGES); timer.stop();
                require(state[0] == 3 && main.getActiveDataFrame() != null, "GUI did not import the selected data");
                require("Water".equals(main.getActiveDataFrame().name), "Table name was not retained");
                checkWater(main.getActiveDataFrame());
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        checkOutputPanel();
        AtomicReference<CoDaPackMain> withoutR = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                app.get().dispose();
                CoDaPackMain.R_available = false;
                var unavailable = new CoDaPackMain();
                withoutR.set(unavailable);
                require(!CoDaPackMain.jMenuBar.itemImportPackages.isEnabled(), "Package menu remained enabled without R");
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        checkOutputPanel();
        SwingUtilities.invokeAndWait(() -> withoutR.get().dispose());
        DataFrame water = app.get().getActiveDataFrame();
        String[] names = water.getNames().toArray(String[]::new);
        RMatrixTransferService.assignMatrix(engine, water.getDetectionLevel(names), names, "DL");
        require(engine.eval("as.integer(sum(DL>0)==29 && all(dim(DL)==c(100,4)))").asInt()==1, "Analysis DL transfer changed the limits");
        System.out.println("PASS: GUI package switch, Water+mdl import, workspace round trip, analysis DL transfer and disabled menu without R.");
    }
}
