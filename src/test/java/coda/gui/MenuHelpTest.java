package coda.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

/** Validate the help consumed by HelpMenu without starting JavaFX or R. */
class MenuHelpTest {
    private static final Path HELP = Path.of("Help");
    private static final Path MENUS = Path.of("src/main/java/coda/gui/menu");

    private static Map<?, ?> readHelp(Path path) throws IOException {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object document = new Yaml(options).load(Files.readString(path));
        return assertInstanceOf(Map.class, document, path.toString());
    }

    private static Map<String, String> helpOptions(Path path) throws IOException {
        Map<?, ?> document = readHelp(path);
        Map<String, String> descriptions = new LinkedHashMap<>();
        if (!document.containsKey("options")) return descriptions;
        List<?> options = assertInstanceOf(List.class, document.get("options"), path.toString());
        for (Object option : options) {
            Map<?, ?> entry = assertInstanceOf(Map.class, option, path.toString());
            assertEquals(1, entry.size(), path + ": one named option per entry");
            for (var item : entry.entrySet()) {
                String label = assertInstanceOf(String.class, item.getKey(), path.toString());
                String description = assertInstanceOf(String.class, item.getValue(), path + ": " + label);
                assertFalse(label.isBlank(), path.toString());
                assertFalse(description.isBlank(), path + ": " + label);
                assertFalse(descriptions.containsKey(label), path + ": duplicated option " + label);
                descriptions.put(label, description);
            }
        }
        return descriptions;
    }

    @Test
    void allHelpPagesHaveTheSchemaUsedByHelpMenu() throws IOException {
        try (var files = Files.list(HELP)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".yaml")).sorted().toList()) {
                Map<?, ?> document = readHelp(path);
                for (String field : List.of("name", "description")) {
                    String text = assertInstanceOf(String.class, document.get(field), path + ": " + field);
                    assertFalse(text.isBlank(), path + ": " + field);
                }
                helpOptions(path);
                for (String field : List.of("notes", "references")) {
                    if (document.containsKey(field)) {
                        assertInstanceOf(String.class, document.get(field), path + ": " + field);
                    }
                }
                if (document.containsKey("links")) {
                    assertInstanceOf(List.class, document.get("links"), path + ": links");
                }
            }
        }
    }

    @Test
    void everyRControlAndItsChoicesAreDocumentedUnderItsCurrentLabel() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Map<?, ?> menu : MenuStructureTest.menuItems()) {
            if (!menu.containsKey("script")) continue;
            Path path = HELP.resolve(menu.get("script").toString().replace(".R", ".yaml"));
            Map<String, String> descriptions = helpOptions(path);
            List<?> controls = assertInstanceOf(List.class, menu.get("controls"), menu.get("id").toString());
            for (Object control : controls) {
                Map<?, ?> entry = assertInstanceOf(Map.class, control);
                for (var item : entry.entrySet()) {
                    if (item.getKey().equals("label")) continue; // Section heading, not an input.
                    Object definition = item.getValue();
                    Object label = definition;
                    if (definition instanceof Map<?, ?> attributes) {
                        label = attributes.containsKey("name") ? attributes.get("name") : attributes.get("label");
                    }
                    String text = descriptions.get(label.toString());
                    if (text == null) {
                        problems.add(menu.get("id") + ": undocumented control " + label);
                    } else if (item.getKey().equals("select") && definition instanceof Map<?, ?> attributes) {
                        for (Object choice : (List<?>) attributes.get("values")) {
                            if (!text.contains(choice.toString())) {
                                problems.add(menu.get("id") + ": " + label + " omits " + choice);
                            }
                        }
                    }
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    private static String normalize(String text) {
        return text.strip().replaceAll("\\s*:\\s*$", "").replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    @Test
    void activeJavaDialogsDocumentTheirNamedControls() throws IOException {
        String dispatch = Files.readString(Path.of("src/main/java/coda/gui/CoDaPackMain.java"));
        var classes = Pattern.compile("new (\\w+Menu)\\(this\\)").matcher(dispatch);
        List<String> problems = new ArrayList<>();
        while (classes.find()) {
            Path source = MENUS.resolve(classes.group(1) + ".java");
            if (!Files.isRegularFile(source)) continue;
            String code = Files.readString(source)
                    .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//[^\\n]*", "");
            var reference = Pattern.compile("yamlUrl\\s*=\\s*\"([^\"]+)\"|setHelpMenuConfiguration\\(\"([^\"]+)\"").matcher(code);
            if (!reference.find()) continue; // Import/export dialogs have no separate help page.
            String filename = reference.group(1) == null ? reference.group(2) : reference.group(1);
            Path path = HELP.resolve(filename);
            assertTrue(Files.isRegularFile(path), source + ": missing " + path);
            Set<String> documented = helpOptions(path).keySet().stream()
                    .map(MenuHelpTest::normalize).collect(java.util.stream.Collectors.toSet());
            // Controls in subsequent workflow steps are reviewed separately; these are the initial dialog inputs.
            String initial = code.split("public void acceptButtonActionPerformed", 2)[0];
            var controls = Pattern.compile("(?:(\\w+)\\s*=\\s*)?new J(?:CheckBox|RadioButton|Button|Label)\\(\"([^\"]+)\"").matcher(initial);
            while (controls.find()) {
                String variable = controls.group(1);
                // Ignore widgets constructed but never added (e.g. the old variation-array Options button).
                if (variable != null && !Pattern.compile("\\.add\\(\\s*" + Pattern.quote(variable) + "\\s*[,)]")
                        .matcher(initial).find()) continue;
                String label = normalize(controls.group(2));
                if (label.isBlank() || Set.of("accept", "cancel", "help").contains(label)) continue;
                if (!documented.contains(label)) problems.add(source.getFileName() + ": undocumented " + controls.group(2));
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }
}
