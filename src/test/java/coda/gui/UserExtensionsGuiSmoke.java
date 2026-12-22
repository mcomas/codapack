package coda.gui;

import coda.DataFrame;
import coda.Variable;
import coda.gui.menu.ConfigurationMenu;
import coda.gui.menu.RBasedGenericMenu_jri;
import coda.gui.menu.RCodeDialog;
import coda.gui.utils.DataSelector1to1;
import coda.service.RIntegrationService;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import org.yaml.snakeyaml.Yaml;

/** Optional graphical/JRI integration checks; not run by the headless test suite. */
public final class UserExtensionsGuiSmoke {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static <T> T find(Container parent, Class<T> type, String text) {
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child) && (text == null || child instanceof AbstractButton button && text.equals(button.getText())))
                return type.cast(child);
            if (child instanceof Container container) {
                T result = find(container, type, text);
                if (result != null) return result;
            }
        }
        return null;
    }
    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    private static JMenuItem item(JMenu menu, String name) {
        for (Component child : menu.getMenuComponents())
            if (child instanceof JMenuItem item && name.equals(item.getText())) return item;
        return null;
    }
    private static JMenu root(String name) {
        for (int i = 0; i < CoDaPackMain.jMenuBar.getMenuCount(); i++) {
            JMenu menu = CoDaPackMain.jMenuBar.getMenu(i);
            if (menu != null && name.equals(menu.getText())) return menu;
        }
        return null;
    }
    private static Map<String, Object> method(String id, boolean testing) {
        Map<String, Object> method = new LinkedHashMap<>();
        method.put("id", id); method.put("code", "r"); method.put("script", "cdp_group_center.R");
        method.put("options", List.of("groups")); method.put("testing", testing);
        method.put("controls", List.of(Map.of("numeric", Map.of("name", "Closure constant", "value", 100))));
        return method;
    }
    private static void writeMenu(Path folder, boolean testing, boolean staticMenus) throws Exception {
        List<Object> roots = new ArrayList<>();
        if (staticMenus) {
            roots.add(Map.of("File", List.of(Map.of("Import", List.of(Map.of("Group Centers", method("GroupCenters", false)))))));
            roots.add(Map.of("Help", List.of(Map.of("Group Centers", method("HelpCentre", false)))));
        } else roots.add(Map.of("Data", List.of(Map.of("Transformation", List.of(Map.of("Group Centers", method("GroupCenters", testing)))))));
        Files.writeString(folder.resolve("menu.yaml"), new Yaml().dump(Map.of("CoDaPack Menu", roots)));
    }
    private static String export(RBasedGenericMenu_jri dialog) throws Exception {
        AtomicReference<String> code = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Timer timer = new Timer(100, event -> {
                for (Window window : Window.getWindows())
                    if (window instanceof RCodeDialog shown && shown.isVisible()) {
                        code.set(find(shown, JTextArea.class, null).getText());
                        shown.dispose(); ((Timer) event.getSource()).stop(); break;
                    }
            });
            timer.start(); find(dialog, JButton.class, "R code").doClick(); timer.stop();
        });
        require(code.get() != null, "R code dialog did not open");
        return code.get();
    }
    private static void waitForAnalysis() throws Exception {
        long deadline = System.nanoTime() + 20_000_000_000L;
        while (RBasedGenericMenu_jri.isAnalysisRunning() && System.nanoTime() < deadline) Thread.sleep(100);
        require(!RBasedGenericMenu_jri.isAnalysisRunning(), "Analysis did not finish");
    }
    private static Timer dismissWarnings() {
        Timer timer = new Timer(100, event -> {
            for (Window window : Window.getWindows())
                if (window instanceof JDialog dialog && dialog.isVisible() && find(dialog, JOptionPane.class, null) != null)
                    dialog.dispose();
        });
        timer.start(); return timer;
    }

    public static void main(String[] args) throws Exception {
        try { execute(Path.of(args[0]), Path.of(args[1])); System.exit(0); }
        catch (Throwable error) { error.printStackTrace(); System.exit(1); }
    }
    private static void execute(Path install, Path work) throws Exception {
        Files.createDirectories(work);
        CoDaPackConf.codapack_menu_yaml = install.resolve("codapack_structure.yaml").toString();
        CoDaPackConf.rScriptPath = install.resolve("Rscripts").toString();
        CoDaPackConf.helpPath = install.resolve("Help").toString();
        CoDaPackConf.configurationFile = work.resolve(".codapack").toString();
        CoDaPackConf.userExtensionsFolder = "";
        CoDaPackConf.testing = false;
        RIntegrationService.initializeNativeLibrary();
        CoDaPackMain.R_available = RIntegrationService.isRAvailable();
        require(CoDaPackMain.R_available, "This smoke test needs R/JRI");
        CoDaPackMain.re = RIntegrationService.initializeEngine(new String[]{"--vanilla", "--no-save"});
        byte[] officialMenu = Files.readAllBytes(Path.of(CoDaPackConf.codapack_menu_yaml));
        String officialScripts = CoDaPackConf.rScriptPath;
        DataFrame data = new DataFrame("Extension example");
        data.addData("A", new double[]{1,2,6,8}); data.addData("B", new double[]{2,4,3,4});
        data.addData("C", new double[]{3,6,1,2}); data.add(new Variable("group", new String[]{"a","a","b","b"}));
        AtomicReference<CoDaPackMain> app = new AtomicReference<>();
        AtomicReference<ConfigurationMenu> configuration = new AtomicReference<>();
        Path folder = work.resolve("user's mètodes");
        SwingUtilities.invokeAndWait(() -> {
            try {
                var main = new CoDaPackMain(); main.addDataFrame(data); main.setBounds(40,40,1000,700); main.setVisible(true);
                app.set(main);
                var settings = new ConfigurationMenu(main); configuration.set(settings); settings.setVisible(true);
                ((JTextField) field(settings, "extensionsFolder")).setText(folder.toString());
                var screenshot = new java.awt.image.BufferedImage(settings.getWidth(), settings.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
                var graphics = screenshot.createGraphics(); settings.paint(graphics); graphics.dispose();
                javax.imageio.ImageIO.write(screenshot, "png", work.resolve("configuration.png").toFile());
                find(settings, JButton.class, "Apply").doClick();
                require(!settings.isVisible(), "Configuration did not apply");
                require(item(root("User method"), "Group Centers [user]") != null, "Template menu not visible");
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        require(Files.isRegularFile(folder.resolve("Help/cdp_group_center.yaml")), "Template help was not created");
        require(CoDaPackConf.userExtensionsFolder.equals(folder.toString()), "Folder was not remembered");
        writeMenu(folder, false, false);
        SwingUtilities.invokeAndWait(() -> {
            find(configuration.get(), JButton.class, "Reload extensions").doClick();
            find(configuration.get(), JButton.class, "Reload extensions").doClick();
            JMenu transformation = (JMenu) item(root("Data"), "Transformation");
            require(item(transformation, "ALR") != null, "Installed transform was lost");
            require(item(transformation, "Group Centers [user]") != null, "Nested user method not visible");
            require(root("User method") == null, "Old user root was not removed");
        });
        require(CoDaPackMain.jMenuBar.item_ids.stream().filter(id -> id.startsWith("user:")).count() == 1,
            "Reload duplicated user entries");
        Files.writeString(folder.resolve("Rscripts/.cdp_helper_functions.R"), "stop('DO NOT LOAD USER HELPERS')\n");
        Path script = folder.resolve("Rscripts/cdp_group_center.R");
        Files.writeString(script, "# USER_SCRIPT_SENTINEL\n" + Files.readString(script));
        AtomicReference<RBasedGenericMenu_jri> active = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                app.get().eventCoDaPack("user:GroupCenters");
                var dialog = app.get().dynamicMenus.get("user:GroupCenters"); active.set(dialog);
                var selector = (DataSelector1to1) dialog.getDataSelector();
                var selected = new DefaultListModel<String>(); selected.addElement("A"); selected.addElement("B"); selected.addElement("C");
                selector.setSelectedData(selected); selector.setSelectedGroup("group");
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        String code = export(active.get());
        require(code.contains("USER_SCRIPT_SENTINEL") && code.contains("cdp_check_compositional = function"), "Export used the wrong resources");
        require(!code.contains("DO NOT LOAD USER HELPERS"), "User folder overrode shared helpers");
        Files.writeString(work.resolve("group_centres_user_export.R"), code);
        String originalScript = Files.readString(script);
        Files.writeString(script, originalScript.replace("cdp_analysis = function(){", "cdp_analysis = function(){ Sys.sleep(1)"));
        SwingUtilities.invokeAndWait(() -> {
            active.get().acceptButtonActionPerformed();
            try { CoDaPackMain.jMenuBar.reloadUserExtensions(folder.toString()); throw new AssertionError("Reloaded during analysis"); }
            catch (java.io.IOException expected) { require(expected.getMessage().contains("Wait"), "Wrong busy message"); }
        });
        waitForAnalysis();
        require(CoDaPackMain.re.eval("as.integer(nrow(cdp_res$dataframe$centers)==2 && max(abs(rowSums(cdp_res$dataframe$centers[,-1])-100))<1e-10)").asInt()==1,
            "User analysis did not return valid centres");
        require(CoDaPackMain.re.eval("as.integer(max(abs(as.numeric(cdp_res$dataframe$centers[1,-1])-c(100/6,200/6,300/6)))<1e-10)").asInt()==1,
            "Unexpected centre for group a");
        Files.writeString(script, originalScript);

        // An invalid reload must leave both the old dispatch map and menu tree intact.
        var oldDialog = app.get().dynamicMenus.get("user:GroupCenters");
        Files.writeString(folder.resolve("menu.yaml"), "CoDaPack Menu: [\n");
        SwingUtilities.invokeAndWait(() -> {
            Timer timer = dismissWarnings();
            find(configuration.get(), JButton.class, "Reload extensions").doClick(); timer.stop();
            require(app.get().dynamicMenus.get("user:GroupCenters") == oldDialog, "Failed reload replaced the active dialog");
            require(item((JMenu)item(root("Data"), "Transformation"), "Group Centers [user]") != null, "Failed reload removed the menu");
        });
        writeMenu(folder, true, false);
        SwingUtilities.invokeAndWait(() -> {
            try {
                CoDaPackMain.jMenuBar.reloadUserExtensions(folder.toString());
                var leaf = item((JMenu)item(root("Data"), "Transformation"), "Group Centers [user]");
                require(!leaf.isVisible() && root("Data").isVisible(), "Testing visibility hid an installed menu");
                CoDaPackMain.jMenuBar.setTestingVisible(true); require(leaf.isVisible(), "Testing item did not become visible");
                CoDaPackMain.jMenuBar.setTestingVisible(false);
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        writeMenu(folder, false, true);
        SwingUtilities.invokeAndWait(() -> {
            try {
                CoDaPackMain.jMenuBar.reloadUserExtensions(folder.toString());
                CoDaPackMain.jMenuBar.reloadUserExtensions(folder.toString());
                require(item(CoDaPackMain.jMenuBar.menuImport, "Group Centers [user]") != null, "File > Import did not merge");
                require(item(CoDaPackMain.jMenuBar.menuHelp, "Group Centers [user]") != null, "Help did not merge");
                CoDaPackMain.jMenuBar.reloadUserExtensions("");
                require(item(CoDaPackMain.jMenuBar.menuImport, "Group Centers [user]") == null, "Disabling left a stale item");
                require(item(CoDaPackMain.jMenuBar.menuHelp, "Group Centers [user]") == null, "Disabling left a stale Help item");
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        writeMenu(folder, false, false);
        SwingUtilities.invokeAndWait(() -> {
            try {
                CoDaPackMain.jMenuBar.reloadUserExtensions(folder.toString());
                for (Window window : Window.getWindows()) window.dispose();
                CoDaPackConf.loadConfiguration();
                var restarted = new CoDaPackMain(); restarted.setVisible(true);
                require(restarted.dynamicMenus.containsKey("user:GroupCenters"), "Startup did not load the saved folder");
                restarted.dispose();
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        Files.writeString(folder.resolve("menu.yaml"), "CoDaPack Menu: [\n");
        SwingUtilities.invokeAndWait(() -> {
            try {
                Timer timer = dismissWarnings();
                var fallback = new CoDaPackMain(); fallback.setVisible(true);
                require(fallback.dynamicMenus.keySet().stream().noneMatch(id -> id.startsWith("user:")), "Invalid startup loaded user items");
                require(CoDaPackMain.jMenuBar.item_ids.contains("TransformationALR"), "Invalid startup lost installed menus");
                var settings = new ConfigurationMenu(fallback);
                ((JTextField) field(settings, "extensionsFolder")).setText("");
                find(settings, JButton.class, "Apply").doClick();
                require(CoDaPackConf.userExtensionsFolder.isBlank(), "Disabling after invalid startup did not clear the saved folder");
                CoDaPackConf.loadConfiguration();
                require(CoDaPackConf.userExtensionsFolder.isBlank(), "Disabled folder was not persisted");
                new Timer(300, event -> { timer.stop(); fallback.dispose(); ((Timer)event.getSource()).stop(); }).start();
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        Thread.sleep(600);
        require(officialScripts.equals(CoDaPackConf.rScriptPath), "User folder replaced the installed script path");
        require(java.util.Arrays.equals(officialMenu, Files.readAllBytes(Path.of(CoDaPackConf.codapack_menu_yaml))), "Installed YAML changed");
        System.out.println("PASS: Configuration, template, nested merge, repeated reload, R execution and code export.");
        System.out.println("PASS: Busy guard, invalid reload rollback, testing visibility, File/Help merge, disable and startup fallback.");
        System.out.println("Exported R script: " + work.resolve("group_centres_user_export.R"));
    }
}
