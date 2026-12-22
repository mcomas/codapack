package coda.service;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UserExtensionsTest {
    @TempDir Path temp;

    private List<Object> installed() throws IOException {
        Path file = temp.resolve("installed.yaml");
        Files.writeString(file, """
            CoDaPack Menu:
              - Data:
                  - Transformation:
                      - ALR: {id: TransformationALR}
              - Statistics:
                  - Transformation: []
            """);
        return UserExtensions.readMenu(file);
    }
    private Path extension() throws IOException {
        Path root = temp.resolve("user's mètodes");
        UserExtensions.initialize(root);
        return root;
    }
    private static String method(String name, String id) {
        return "- " + name + ":\n    id: " + id + "\n    code: r\n"
            + "    script: cdp_group_center.R\n    options: [groups]\n"
            + "    controls: []\n";
    }
    private static List<String> ids(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof Map<?, ?> map) {
            if (map.get("id") instanceof String id) result.add(id);
            map.values().forEach(child -> result.addAll(ids(child)));
        } else if (value instanceof List<?> list) list.forEach(child -> result.addAll(ids(child)));
        return result;
    }

    @Test void initializesCompleteTemplateAndNeverOverwritesAnExistingMenu() throws Exception {
        Path root = extension();
        var loaded = UserExtensions.load(installed(), root);
        assertEquals(1, loaded.resources().size());
        assertTrue(Files.isRegularFile(root.resolve("README.md")));
        assertEquals(root.resolve("Rscripts/cdp_group_center.R"), loaded.resources().get("user:GroupCenters").script());
        assertEquals(root.resolve("Help/cdp_group_center.yaml"), loaded.resources().get("user:GroupCenters").help());
        Files.writeString(root.resolve("menu.yaml"), "keep this user's file\n");
        UserExtensions.initialize(root);
        assertEquals("keep this user's file\n", Files.readString(root.resolve("menu.yaml")));
        assertFalse(Files.exists(root.resolve("Rscripts/.cdp_helper_functions.R")));
    }

    @Test void refusesUnrelatedNonEmptyFolderWithoutChangingIt() throws Exception {
        Path root = temp.resolve("not-an-extension");
        Files.createDirectory(root);
        Files.writeString(root.resolve("notes.txt"), "keep");
        assertThrows(IOException.class, () -> UserExtensions.initialize(root));
        assertFalse(Files.exists(root.resolve("menu.yaml")));
        assertEquals("keep", Files.readString(root.resolve("notes.txt")));
    }

    @Test void mergesByFullPathAndNamespacesSameNamedInstalledMethod() throws Exception {
        Path root = extension();
        Files.writeString(root.resolve("menu.yaml"), "CoDaPack Menu:\n  - Data:\n      - Transformation:\n"
            + method("ALR", "TransformationALR").indent(10)
            + "  - Statistics:\n      - Transformation:\n" + method("ALR", "OtherALR").indent(10));
        List<Object> base = installed();
        var before = base.toString();
        var first = UserExtensions.load(base, root);
        var second = UserExtensions.load(base, root);
        assertEquals(List.of("TransformationALR", "user:TransformationALR", "user:OtherALR"), ids(first.menus()));
        assertEquals(first.menus(), second.menus());
        assertEquals(before, base.toString());
        assertTrue(first.menus().toString().contains("ALR [user]"));
        assertEquals(2, first.menus().size());
    }

    @Test void canCreateNewNestedMenusAndDisableExtensions() throws Exception {
        Path root = extension();
        Files.writeString(root.resolve("menu.yaml"), "CoDaPack Menu:\n  - User method:\n      - Local:\n"
            + method("Centre", "Centre").indent(10));
        var base = installed();
        var loaded = UserExtensions.load(base, root);
        assertTrue(loaded.menus().toString().contains("Centre [user]"));
        var disabled = UserExtensions.load(base, null);
        assertEquals(List.of("TransformationALR"), ids(disabled.menus()));
        assertTrue(disabled.resources().isEmpty());
        Files.writeString(root.resolve("menu.yaml"), "CoDaPack Menu: []\n");
        assertEquals(base, UserExtensions.load(base, root).menus());
    }

    @Test void rejectsDuplicateUserIdsAcrossDifferentPaths() throws Exception {
        Path root = extension();
        Files.writeString(root.resolve("menu.yaml"), "CoDaPack Menu:\n  - One:\n"
            + method("First", "Same").indent(6) + "  - Two:\n" + method("Second", "Same").indent(6));
        String message = assertThrows(IOException.class, () -> UserExtensions.load(installed(), root)).getMessage();
        assertTrue(message.contains("duplicate user method id"));
        assertTrue(message.contains("Two > Second"));
    }

    @Test void syntaxAndDuplicateYamlKeysGiveFileAndLine() throws Exception {
        Path root = extension();
        Files.writeString(root.resolve("menu.yaml"), "CoDaPack Menu: [\n");
        String message = assertThrows(IOException.class, () -> UserExtensions.load(installed(), root)).getMessage();
        assertTrue(message.matches("(?s).*menu.yaml:\\d+:\\d+:.*"));
        Files.writeString(root.resolve("menu.yaml"), "CoDaPack Menu: []\nCoDaPack Menu: []\n");
        assertThrows(IOException.class, () -> UserExtensions.load(installed(), root));
    }

    @Test void rejectsMissingResourcesAndBadContract() throws Exception {
        Path root = extension();
        Path script = root.resolve("Rscripts/cdp_group_center.R");
        Files.writeString(script, "# cdp_check = function() {}\ncdp_analysis = function() {}\n");
        assertTrue(assertThrows(IOException.class, () -> UserExtensions.load(installed(), root))
            .getMessage().contains("must define cdp_check"));
        Files.delete(script);
        assertTrue(assertThrows(IOException.class, () -> UserExtensions.load(installed(), root))
            .getMessage().contains("file not found"));
    }

    @Test void rejectsBrokenHelpAndPathsOutsideTheExtension() throws Exception {
        Path root = extension();
        Files.writeString(root.resolve("Help/cdp_group_center.yaml"), "name: Broken\n");
        assertTrue(assertThrows(IOException.class, () -> UserExtensions.load(installed(), root))
            .getMessage().contains("help needs name and description"));
        String menu = Files.readString(root.resolve("menu.yaml"));
        Files.writeString(root.resolve("menu.yaml"), menu.replace("cdp_group_center.R", "../outside.R"));
        assertTrue(assertThrows(IOException.class, () -> UserExtensions.load(installed(), root))
            .getMessage().contains("must stay inside"));
    }

    @Test void rejectsInvalidControlsOptionsAndTestingFlags() throws Exception {
        Path root = extension();
        String good = Files.readString(root.resolve("menu.yaml"));
        for (String invalid : List.of(
                good.replace("numeric:", "not_a_control:"),
                good.replace("options: [groups]", "options: [unknown]"),
                good.replace("controls:", "testing: yes-please\n          controls:"),
                good.replace("numeric: {name: \"Closure constant\", value: 100}",
                    "basis: {name: Partition, selector: Y}"))) {
            Files.writeString(root.resolve("menu.yaml"), invalid);
            assertThrows(IOException.class, () -> UserExtensions.load(installed(), root));
        }
    }

    @Test void anInstalledLeafCannotBeTurnedIntoASubmenu() throws Exception {
        Path root = extension();
        Files.writeString(root.resolve("menu.yaml"), "CoDaPack Menu:\n  - Data:\n      - Transformation:\n          - ALR:\n"
            + method("Child", "Child").indent(14));
        assertTrue(assertThrows(IOException.class, () -> UserExtensions.load(installed(), root))
            .getMessage().contains("cannot become a submenu"));
    }
}
