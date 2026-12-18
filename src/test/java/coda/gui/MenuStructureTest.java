package coda.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Checks that every R-based entry of the menu definition points to an R
 * script that exists and follows the CoDaPack script contract, and that it
 * has a help page.
 */
public class MenuStructureTest {

    public static final Path MENU_FILE = Path.of("codapack_structure.yaml");
    public static final Path SCRIPTS_DIR = Path.of("Rscripts");
    public static final Path HELP_DIR = Path.of("Help");

    /** The R scripts referenced from the menu definition. */
    public static Set<String> menuScripts() throws IOException {
        Object menu;
        try (Reader reader = Files.newBufferedReader(MENU_FILE, StandardCharsets.UTF_8)) {
            menu = new Yaml().load(reader);
        }
        Set<String> scripts = new TreeSet<>();
        collectScripts(menu, scripts);
        return scripts;
    }

    private static void collectScripts(Object node, Set<String> scripts) {
        if (node instanceof Map<?, ?> map) {
            Object script = map.get("script");
            if (script != null) {
                scripts.add(script.toString());
            }
            map.values().forEach(v -> collectScripts(v, scripts));
        } else if (node instanceof List<?> list) {
            list.forEach(v -> collectScripts(v, scripts));
        }
    }

    /** Every item of the menu definition: maps with an "id". */
    public static List<Map<?, ?>> menuItems() throws IOException {
        Object menu;
        try (Reader reader = Files.newBufferedReader(MENU_FILE, StandardCharsets.UTF_8)) {
            menu = new Yaml().load(reader);
        }
        List<Map<?, ?>> items = new ArrayList<>();
        collectItems(menu, items);
        return items;
    }

    private static void collectItems(Object node, List<Map<?, ?>> items) {
        if (node instanceof Map<?, ?> map) {
            if (map.containsKey("id")) {
                items.add(map);
            }
            map.values().forEach(v -> collectItems(v, items));
        } else if (node instanceof List<?> list) {
            list.forEach(v -> collectItems(v, items));
        }
    }

    @Test
    void menuIdsAreUnique() throws IOException {
        // Menu items are dispatched by id, because several items share a name.
        Set<String> seen = new TreeSet<>();
        Set<String> duplicated = new TreeSet<>();
        for (Map<?, ?> item : menuItems()) {
            String id = String.valueOf(item.get("id"));
            if (!seen.add(id)) {
                duplicated.add(id);
            }
        }
        assertTrue(duplicated.isEmpty(), "Duplicated menu ids: " + duplicated);
    }

    @Test
    void testingFlagIsBoolean() throws IOException {
        for (Map<?, ?> item : menuItems()) {
            if (item.containsKey("testing")) {
                assertTrue(item.get("testing") instanceof Boolean,
                        item.get("id") + ": testing must be true or false");
            }
        }
    }

    @Test
    void lassoSelectValuesAreKnownToTheScript() throws IOException {
        // The lasso script compares the selected values with literal strings:
        // renaming a value only in the menu would silently change the analysis.
        String script = Files.readString(SCRIPTS_DIR.resolve("cdp_lasso_regularization.R"));
        int checked = 0;
        for (Map<?, ?> item : menuItems()) {
            if (!"cdp_lasso_regularization.R".equals(item.get("script"))) {
                continue;
            }
            for (Object control : (List<?>) item.get("controls")) {
                if (control instanceof Map<?, ?> c && c.get("select") instanceof Map<?, ?> select) {
                    for (Object value : (List<?>) select.get("values")) {
                        checked++;
                        assertTrue(script.contains("'" + value + "'"),
                                item.get("id") + ": value '" + value + "' of " + select.get("name")
                                        + " is not used in cdp_lasso_regularization.R");
                    }
                }
            }
        }
        assertTrue(checked > 0, "No lasso select values found");
    }

    @Test
    void menuReferencesRScripts() throws IOException {
        assertFalse(menuScripts().isEmpty(), "No R scripts found in " + MENU_FILE);
    }

    @Test
    void everyMenuScriptExistsAndDefinesTheContract() throws IOException {
        List<String> problems = new ArrayList<>();
        for (String script : menuScripts()) {
            Path path = SCRIPTS_DIR.resolve(script);
            if (!Files.isRegularFile(path)) {
                problems.add(script + ": file not found");
                continue;
            }
            String code = Files.readString(path, StandardCharsets.UTF_8);
            for (String function : List.of("cdp_check", "cdp_analysis")) {
                if (!code.matches("(?s).*\\b" + function + "\\s*(=|<-)\\s*function.*")) {
                    problems.add(script + ": does not define " + function + "()");
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyMenuScriptHasAHelpPage() throws IOException {
        List<String> missing = new ArrayList<>();
        for (String script : menuScripts()) {
            Path help = HELP_DIR.resolve(script.replace(".R", ".yaml"));
            if (!Files.isRegularFile(help)) {
                missing.add(help.toString());
            }
        }
        assertTrue(missing.isEmpty(), "Missing help pages:\n" + String.join("\n", missing));
    }

    @Test
    void helperFunctionsExist() {
        assertTrue(Files.isRegularFile(SCRIPTS_DIR.resolve(".cdp_helper_functions.R")));
    }
}
