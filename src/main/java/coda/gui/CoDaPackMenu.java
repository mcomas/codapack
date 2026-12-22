/**	
 *	Copyright 2011-2016 Marc Comas - Santiago Thió
 *
 *	This file is part of CoDaPack.
 *
 *  CoDaPack is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  CoDaPack is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with CoDaPack.  If not, see <http://www.gnu.org/licenses/>.
 */

/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */
package coda.gui;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;

import java.nio.file.Path;
import java.util.List;
import java.awt.Component;
import javax.swing.SwingUtilities;
import coda.service.UserExtensions;

import coda.ext.json.JSONArray;
import coda.ext.json.JSONException;
import coda.ext.json.JSONObject;
import coda.gui.menu.RBasedGenericMenu_jri;
import coda.gui.utils.DataSelector;
import coda.gui.utils.DataSelector1to1;
import coda.gui.utils.DataSelector1to2;

/**
 *
 * @author marc
 */
public class CoDaPackMenu extends JMenuBar {

    private static final String[] R_DEPENDENT_MENU_IDS = {
        "Discretize",
        "CalculateNewVar",
        "SortData",
        "AdvancedFilter"
    };

    public HashMap<String,String> item_key = new HashMap<>();
    // Ids of the items defined in codapack_structure.yaml. These items use
    // their id as action command, because several items share the same text.
    public HashSet<String> item_ids = new HashSet<>();
    // Items marked "testing: true" in codapack_structure.yaml, shown only when
    // the testing option is on.
    private final ArrayList<JMenuItem> testingItems = new ArrayList<>();

    public JMenu menuFile;
    public final String ITEM_FILE = "File";
    public JMenuItem itemOpen;
    public final String ITEM_OPEN = "Open Workspace";
    public JMenuItem itemAdd;
    public final String ITEM_ADD = "Add Workspace...";
    public JMenuItem itemSave;
    public final String ITEM_SAV = "Save Workspace...";
    public JMenuItem itemSaveWork;
    public final String ITEM_SAVE = "Save as...";
    public JMenu menuRecent;
    public final String ITEM_RECENT = "Recent Workspace";
    public JMenuItem itemClearRecent;
    public final String ITEM_CLEAR_RECENT = "Clear Items";
    public JMenuItem itemNewDF;
    public final String ITEM_NEWDF = "New DataFrame";
    public JMenu menuImport;
    public final String ITEM_IMPORT = "Import";
    public JMenuItem itemImportXLS;
    public final String ITEM_IMPORT_XLS = "Import XLS Data...";
    public JMenuItem itemImportCSV;
    public final String ITEM_IMPORT_CSV = "Import CSV/Text Data...";
    public JMenuItem itemImportRDA;
    public final String ITEM_IMPORT_RDA = "Import R Data...";
    public final String ITEM_IMPORT_PACKAGES = "R package datasets...";
    public JMenuItem itemImportPackages;
    public JMenu menuExport;
    public final String ITEM_EXPORT = "Export";
    public JMenuItem itemExportXLS;
    public final String ITEM_EXPORT_XLS = "Export Data to XLS...";
    public JMenuItem itemExportCSV;
    public final String ITEM_EXPORT_CSV = "Export CSV/Text Data...";
    public JMenuItem itemExportR;
    public final String ITEM_EXPORT_R = "Export Data to R Data...";
    public JMenuItem itemdelDataFrame;
    public final String ITEM_DEL_DATAFRAME = "Delete Table";
    public JMenuItem itemDeleteAllTables;
    public final String ITEM_DELETE_ALL_TABLES = "Delete All Tables";
    public JMenuItem itemClearOutputs;
    public final String ITEM_CLEAR_OUTPUTS = "Clear the Output";

    public JMenuItem itemConfiguration;
    public final String ITEM_CONF = "Configuration";
    public JMenuItem itemQuit;
    public final String ITEM_QUIT = "Quit CoDaPack";

    CoDaPackMain mainApplication;

    public JMenu menuHelp;
    public final String ITEM_HELP = "Help";
    // public JMenuItem itemForceUpdate;
    // public final String ITEM_FORCE_UPDATE = "Check for Updates";
    public final String ITEM_CHECK_UPDATES = "Check for updates...";
    public JMenuItem itemCheckUpdates;
    public JMenuItem itemAbout;
    public final String ITEM_ABOUT = "About";
    public JMenuItem itemR_Test;
    public final String R_TEST = "Get R status";

    public JMenu menuDevelopment;
    public final String ITEM_DEVELOPMENT = "Development";
    public JMenuItem itemModelS0;
    public final String ITEM_MODEL_S0 = "Model S0";
    public JMenuItem itemModelS1;
    public final String ITEM_MODEL_S1 = "Model S1";
    public JMenuItem itemModelS2;
    public final String ITEM_MODEL_S2 = "Model S2";
    public JMenuItem itemModelS3;
    public final String ITEM_MODEL_S3 = "Model S3";
    public JMenuItem itemModelS4;
    public final String ITEM_MODEL_S4 = "Model S4";

    // public JMenuItem itemModelAddtoHTMLJavaScript;
    // public final String ITEM_MODEL_AddtoHTMLJavaScript = "Add to HTML JavaScript";




    private boolean isRDependentMenuId(String id) {
        for (String rDependentId : R_DEPENDENT_MENU_IDS) {
            if (rDependentId.equals(id)) {
                return true;
            }
        }
        return false;
    }


    private JMenuItem addJMenuItem(JMenu menu, JMenuItem item, String title) {
        // item.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_I,
        // java.awt.event.InputEvent.CTRL_MASK));
        menu.add(item);
        item.setText(title);
        item.addActionListener(new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                JMenuItem jMenuItem = (JMenuItem) evt.getSource();
                // The id for items defined in the YAML menu, the text otherwise
                String title = jMenuItem.getActionCommand();
                for (CoDaPackMenuListener e : listeners) {
                    e.menuItemClicked(title);
                }
            }
        });
        return item;
    }

    public void saveLoadRecentFiles() {

    }

    HashMap<String, JMenuItem> recentFile;

    // Definició del LinkedHashMap que farà la gestió dels arxius recents
    LinkedHashMap<String, String> newRecentFile = new LinkedHashMap();

    // Afegeix o actualitza la llista d'arxius recents
    public void saveRecentFile(String rf) {
        String pathFile;
        // Si la te, li treiem l'inici al nom del path
        if (rf.startsWith("format:codapack?")) {
            pathFile = rf.substring(16);
        } else
            pathFile = rf;
        // Obtenim el nom del fitxer amb l'extensió, que utilitzarem com a clau
        String fname = new File(pathFile).getName();
        // Comprovem si el fitxer es troba al hashmap, si es troba l'eliminem
        if (newRecentFile.containsKey(pathFile)) {
            newRecentFile.remove(pathFile);
        }
        // Inserim clau valor al final del hashmap
        newRecentFile.put(pathFile, pathFile);
        // Actualitzada la llista anem a actualitzar el menu i l'acció pertinent
        loadRecentFiles();
    }

    // S'encarrega d'escriure el submenú Recent Files i definir l'acció pertinent
    public void loadRecentFiles() {
        // Borra tots els items del menú Recent Files
        menuRecent.removeAll();
        // Comprovem que hi hagi entrada per posar a Recent Files
        if (newRecentFile.size() > 0) {
            // Creem la colecció i l'iterador per a recorrer els valors del LinkedHashMap
            Collection c = newRecentFile.values();
            Iterator itr = c.iterator();
            String[] v = new String[newRecentFile.size()];
            int j = 0;
            // Fem el recorregut pertinent per posar els paths en l'array
            while (itr.hasNext()) {
                String s = (String) itr.next();
                v[j] = s;
                j++;
            }
            for (int i = v.length - 1; i >= 0; i--) {
                // Creem i afegim el valor a Recent Files
                JMenuItem item = new JMenuItem();
                menuRecent.add(item);
                // Tornem a posar el prefix al pathFile
                String s1 = "format:codapack?";
                final String rf = s1.concat(v[i]);
                // Posem el text al item
                item.setText(v[i]);
                // Definim l'acció a realitzar al clicar l'item
                item.addActionListener(new java.awt.event.ActionListener() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent evt) {
                        JMenuItem jMenuItem = (JMenuItem) evt.getSource();
                        String title = jMenuItem.getText();
                        for (CoDaPackMenuListener e : listeners) {
                            e.menuItemClicked(rf);
                        }
                        active_path = title;
                    }
                });
            }
        }
        // Afegim un separador i l'item Clear Items a Recent Files
        menuRecent.addSeparator();
        addJMenuItem(menuRecent, itemClearRecent, ITEM_CLEAR_RECENT);
    }

    // Aquest mètode emplena el LinkedHashMap des de l'arxiu .recent_files cada
    // vegada que s'inicia el programa
    public void fillRecentFiles() {
        File arx = null;
        FileReader fr = null;
        BufferedReader br = null;
        try {
            arx = new File(CoDaPackConf.recentFiles);
            arx.createNewFile();
            fr = new FileReader(arx);
            br = new BufferedReader(fr);
            String linia;
            while ((linia = br.readLine()) != null) {
                newRecentFile.put(linia, linia);
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            try {
                if (null != fr)
                    fr.close();
            } catch (Exception e2) {
                e2.printStackTrace();
            }
        }
    }

    // Aquest mètode sobreescriu l'arxiu .recent_files, quan es tanca el programa i
    // cada vegada que es fa un Clear Items
    public void copyRecentFiles() {
        FileWriter fit = null;
        PrintWriter pw = null;
        try {
            fit = new FileWriter(CoDaPackConf.recentFiles);
            pw = new PrintWriter(fit);
            String s;
            Collection c = newRecentFile.values();
            Iterator itr = c.iterator();
            if (newRecentFile.size() > 20) {
                int i = newRecentFile.size() - 20;
                for (int j = 0; j < i; j++) {
                    itr.next();
                }
            }
            while (itr.hasNext()) {
                s = (String) itr.next();
                pw.println(s);
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            try {
                if (null != fit)
                    fit.close();
            } catch (Exception e2) {
                e2.printStackTrace();
            }
        }
    }

    // Neteja el menu Recent Files
    public void removeRecentFiles() {
        newRecentFile.clear();
        copyRecentFiles();
        loadRecentFiles();
    }
    private List<Object> installedMenus = List.of();
    private final List<JMenu> yamlMenus = new ArrayList<>();
    private final List<Attachment> staticAttachments = new ArrayList<>();
    private String loadedExtensionsFolder = "";
    private record Attachment(JMenu parent, Component component) { }

    private static final class MenuState {
        final List<JMenu> roots = new ArrayList<>();
        final HashMap<String, RBasedGenericMenu_jri> dialogs = new HashMap<>();
        final HashMap<String, String> keys = new HashMap<>();
        final HashSet<String> ids = new HashSet<>();
        final ArrayList<JMenuItem> testing = new ArrayList<>();
        final List<Attachment> attachments = new ArrayList<>();
        void dispose() { dialogs.values().forEach(RBasedGenericMenu_jri::dispose); }
    }

    private JMenu createMenu(String name) {
        JMenu menu = new JMenu(name);
        menu.putClientProperty("codapack.menu.name", name);
        return menu;
    }

    private boolean fillMenu(JMenu parent, JSONArray entries, MenuState state,
            Map<String, UserExtensions.Resources> resources) throws JSONException {
        int children = 0;
        int testingChildren = 0;
        for (int i = 0; i < entries.length(); i++) {
            if (entries.get(i) instanceof String) { parent.addSeparator(); continue; }
            JSONObject entry = entries.getJSONObject(i);
            String name = (String) entry.keys().next();
            children++;
            if (entry.get(name) instanceof JSONObject method) {
                String id = method.getString("id");
                state.keys.put(name, id);
                if (!state.ids.add(id)) throw new JSONException("Duplicate method id: " + id);
                JMenuItem item = new JMenuItem();
                if (!CoDaPackMain.R_available && (isRDependentMenuId(id) ||
                        "r".equals(method.optString("code", "")))) item.setEnabled(false);
                if ("r".equals(method.optString("code", ""))) {
                    List<String> options = new ArrayList<>();
                    if (method.has("options")) {
                        if (method.get("options") instanceof String option) options.add(option);
                        else {
                            JSONArray array = method.getJSONArray("options");
                            for (int j = 0; j < array.length(); j++) options.add(array.getString(j));
                        }
                    }
                    boolean groups = options.contains("groups");
                    int type = options.contains("only_categoric") ? DataSelector.ONLY_CATEGORIC
                        : options.contains("all_variables") ? DataSelector.ALL_VARIABLES : DataSelector.ONLY_NUMERIC;
                    DataSelector selector;
                    if (options.contains("2selectors")) {
                        DataSelector1to2 two = new DataSelector1to2(mainApplication.getActiveDataFrame(), groups, type);
                        if (method.has("textA")) two.setTextA(method.getString("textA"));
                        if (method.has("textB")) two.setTextB(method.getString("textB"));
                        selector = two;
                    } else {
                        DataSelector1to1 one = new DataSelector1to1(mainApplication.getActiveDataFrame(), groups, type);
                        if (method.has("textA")) one.setTextSelector(method.getString("textA"));
                        if (method.has("textB")) one.setTextGroups(method.getString("textB"));
                        selector = one;
                    }
                    RBasedGenericMenu_jri dialog = new RBasedGenericMenu_jri(mainApplication, CoDaPackMain.re,
                        name, method.getString("script"), method.getJSONArray("controls"), selector);
                    state.dialogs.put(id, dialog);
                    if (resources.containsKey(id)) {
                        var local = resources.get(id);
                        dialog.setUserResources(local.script(), local.help());
                    }
                }
                addJMenuItem(parent, item, name);
                item.setActionCommand(id);
                if (method.optBoolean("testing", false)) { state.testing.add(item); testingChildren++; }
            } else {
                JMenu submenu = createMenu(name);
                if (fillMenu(submenu, entry.getJSONArray(name), state, resources)) {
                    submenu.setText(name + " [testing]");
                    state.testing.add(submenu);
                    testingChildren++;
                }
                parent.add(submenu);
            }
        }
        return children > 0 && children == testingChildren;
    }

    private void planStaticAdditions(JMenu target, JMenu incoming, MenuState state) throws IOException {
        for (Component component : incoming.getMenuComponents()) {
            if (component instanceof JMenu submenu) {
                String name = (String) submenu.getClientProperty("codapack.menu.name");
                JMenu existing = null;
                for (Component child : target.getMenuComponents()) {
                    if (staticAttachments.stream().anyMatch(a -> a.component() == child)) continue;
                    if (child instanceof JMenuItem item && name.equals(item.getText())) {
                        if (!(item instanceof JMenu)) throw new IOException(name + " is an installed method, not a submenu.");
                        existing = (JMenu) item;
                    }
                }
                if (existing != null) { planStaticAdditions(existing, submenu, state); continue; }
            }
            state.attachments.add(new Attachment(target, component));
        }
    }

    private MenuState prepare(UserExtensions.Loaded definition) throws IOException {
        MenuState state = new MenuState();
        try {
            JSONArray entries = new JSONArray(definition.menus());
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.getJSONObject(i);
                String name = (String) entry.keys().next();
                JMenu menu = createMenu(name);
                if (fillMenu(menu, entry.getJSONArray(name), state, definition.resources())) {
                    menu.setText(name + " [testing]"); state.testing.add(menu);
                }
                if (name.equals(ITEM_FILE)) planStaticAdditions(menuFile, menu, state);
                else if (name.equals(ITEM_HELP)) planStaticAdditions(menuHelp, menu, state);
                else state.roots.add(menu);
            }
            return state;
        } catch (JSONException | RuntimeException error) {
            state.dispose();
            throw new IOException("Unable to build menus: " + error.getMessage(), error);
        } catch (IOException error) { state.dispose(); throw error; }
    }

    private void install(MenuState state) {
        mainApplication.dynamicMenus.values().forEach(RBasedGenericMenu_jri::dispose);
        mainApplication.dynamicMenus.clear();
        mainApplication.dynamicMenus.putAll(state.dialogs);
        yamlMenus.forEach(this::remove);
        yamlMenus.clear();
        for (Attachment old : staticAttachments) old.parent().remove(old.component());
        staticAttachments.clear();
        staticAttachments.addAll(state.attachments);
        for (Attachment addition : state.attachments) addition.parent().add(addition.component());
        int index = getComponentZOrder(menuHelp);
        for (JMenu menu : state.roots) { add(menu, index++); yamlMenus.add(menu); }
        item_key.clear(); item_key.putAll(state.keys);
        item_ids.clear(); item_ids.addAll(state.ids);
        testingItems.clear(); testingItems.addAll(state.testing);
        setTestingVisible(CoDaPackConf.testing);
    }

    private void initializeMenus() {
        try {
            installedMenus = UserExtensions.readMenu(Path.of(CoDaPackConf.codapack_menu_yaml));
            try {
                Path folder = CoDaPackConf.userExtensionsFolder.isBlank() ? null : Path.of(CoDaPackConf.userExtensionsFolder);
                install(prepare(UserExtensions.load(installedMenus, folder)));
                loadedExtensionsFolder = folder == null ? "" : folder.toAbsolutePath().normalize().toString();
            } catch (IOException | RuntimeException error) {
                install(prepare(UserExtensions.load(installedMenus, null)));
                reportStartupError(error);
            }
        } catch (IOException | RuntimeException error) { reportStartupError(error); }
    }

    private void reportStartupError(Exception error) {
        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(mainApplication,
            "User methods could not be loaded. Installed menus remain available.\n\n" + error.getMessage(),
            "CoDaPack menus", JOptionPane.WARNING_MESSAGE));
    }

    public String getLoadedExtensionsFolder() { return loadedExtensionsFolder; }

    /** Prepare first, persist the folder, then swap the menus on the Swing thread. */
    public void reloadUserExtensions(String folder) throws IOException {
        if (RBasedGenericMenu_jri.isAnalysisRunning())
            throw new IOException("Wait for the current R analysis to finish before reloading user methods.");
        Path root = folder.isBlank() ? null : Path.of(folder.trim()).toAbsolutePath().normalize();
        if (root != null) UserExtensions.initialize(root);
        MenuState state = prepare(UserExtensions.load(installedMenus, root));
        String selected = root == null ? "" : root.toString();
        try {
            if (!selected.equals(CoDaPackConf.userExtensionsFolder)) CoDaPackConf.saveUserExtensionsPreference(selected);
        } catch (IOException error) { state.dispose(); throw error; }
        install(state);
        loadedExtensionsFolder = selected;
    }

    // Shows or hides the features under development.
    public void setTestingVisible(boolean visible){
        for(JMenuItem item : testingItems){
            item.setVisible(visible);
        }
        revalidate();
        repaint();
    }
    public CoDaPackMenu(CoDaPackMain mainApp){

        mainApplication = mainApp;

        this.recentFile = new HashMap<String, JMenuItem>();

        

        menuFile = new JMenu();
        itemOpen = new JMenuItem();
        itemAdd = new JMenuItem();
        itemSave = new JMenuItem();
        itemSaveWork = new JMenuItem();
        menuRecent = new JMenu();
        itemClearRecent = new JMenuItem();
        itemNewDF = new JMenuItem();
        menuImport = new JMenu();
        itemImportCSV = new JMenuItem();
        itemImportXLS = new JMenuItem();
        itemImportRDA = new JMenuItem();
        itemImportPackages = new JMenuItem();
        menuExport = new JMenu();
        itemExportCSV = new JMenuItem();
        itemExportXLS = new JMenuItem();
        itemExportR = new JMenuItem();
        itemdelDataFrame = new JMenuItem();
        itemDeleteAllTables = new JMenuItem();
        itemClearOutputs = new JMenuItem();
        itemConfiguration = new JMenuItem();
        itemQuit = new JMenuItem();

        
        menuHelp = new JMenu();
        //itemForceUpdate = new JMenuItem();
        itemAbout = new JMenuItem();
        itemCheckUpdates = new JMenuItem();
        itemR_Test = new JMenuItem();
        if(!CoDaPackMain.R_available) itemR_Test.setEnabled(false);

        menuDevelopment = new JMenu();
        itemModelS0 = new JMenuItem();
        itemModelS1 = new JMenuItem();
        itemModelS2 = new JMenuItem();
        itemModelS3 = new JMenuItem();
        itemModelS4 = new JMenuItem();
        //itemModelAddtoHTMLJavaScript = new JMenuItem();


        menuFile.setText(ITEM_FILE);
        addJMenuItem(menuFile, itemOpen, ITEM_OPEN);
        addJMenuItem(menuFile, itemAdd, ITEM_ADD);
        addJMenuItem(menuFile, itemSave, ITEM_SAV);
        addJMenuItem(menuFile, itemSaveWork, ITEM_SAVE);
        menuRecent.setText(ITEM_RECENT);
        menuFile.add(menuRecent);
        fillRecentFiles();
        loadRecentFiles();

        menuFile.addSeparator();
        addJMenuItem(menuFile, itemdelDataFrame, ITEM_DEL_DATAFRAME);
        addJMenuItem(menuFile, itemDeleteAllTables, ITEM_DELETE_ALL_TABLES);
        addJMenuItem(menuFile, itemClearOutputs, ITEM_CLEAR_OUTPUTS);

        menuFile.addSeparator();
        menuImport.setText(ITEM_IMPORT);
        menuFile.add(menuImport);
        addJMenuItem(menuImport, itemImportCSV, ITEM_IMPORT_CSV);
        addJMenuItem(menuImport, itemImportXLS, ITEM_IMPORT_XLS);
        addJMenuItem(menuImport, itemImportRDA, ITEM_IMPORT_RDA);
        if(!CoDaPackMain.R_available) itemImportRDA.setEnabled(false);
        addJMenuItem(menuImport, itemImportPackages, ITEM_IMPORT_PACKAGES);
        if(!CoDaPackMain.R_available) itemImportPackages.setEnabled(false);

        menuExport.setText(ITEM_EXPORT);
        menuFile.add(menuExport);
        addJMenuItem(menuExport, itemExportCSV, ITEM_EXPORT_CSV);
        addJMenuItem(menuExport, itemExportXLS, ITEM_EXPORT_XLS);
        addJMenuItem(menuExport, itemExportR, ITEM_EXPORT_R);
        if(!CoDaPackMain.R_available) itemExportR.setEnabled(false);

        menuFile.addSeparator();
        addJMenuItem(menuFile, itemConfiguration, ITEM_CONF);
        menuFile.addSeparator();
        addJMenuItem(menuFile, itemQuit, ITEM_QUIT);
        menuFile.addSeparator();
        add(menuFile);


        menuHelp.setText(ITEM_HELP);
        //addJMenuItem(menuHelp, itemForceUpdate, ITEM_FORCE_UPDATE);
        addJMenuItem(menuHelp, itemAbout, ITEM_ABOUT);
        addJMenuItem(menuHelp, itemCheckUpdates, ITEM_CHECK_UPDATES);
        addJMenuItem(menuHelp, itemR_Test, R_TEST);
        add(menuHelp);
        initializeMenus();
        setTestingVisible(CoDaPackConf.testing);

        menuDevelopment.setText(ITEM_DEVELOPMENT);
        addJMenuItem(menuDevelopment, itemModelS0, ITEM_MODEL_S0);
        addJMenuItem(menuDevelopment, itemModelS1, ITEM_MODEL_S1);
        addJMenuItem(menuDevelopment, itemModelS2, ITEM_MODEL_S2);
        addJMenuItem(menuDevelopment, itemModelS3, ITEM_MODEL_S3);
        addJMenuItem(menuDevelopment, itemModelS4, ITEM_MODEL_S4);
        //addJMenuItem(menuDevelopment, itemModelAddtoHTMLJavaScript, ITEM_MODEL_AddtoHTMLJavaScript);

    }

    public void addDataFrame() {

    }

    /*
     * 
     * Delegating events
     */
    ArrayList<CoDaPackMenuListener> listeners = new ArrayList<CoDaPackMenuListener>();

    public void addCoDaPackMenuListener(CoDaPackMenuListener listener) {
        listeners.add(listener);
    }

    public interface CoDaPackMenuListener {
        public void menuItemClicked(String label);
    }

    public void activeDevMenu() {
        add(menuDevelopment);
        this.repaint();
        super.updateUI();
    }

    public void disableDevMenu() {
        remove(menuDevelopment);
        this.repaint();
        super.updateUI();
    }


     public String active_path = null;
}
