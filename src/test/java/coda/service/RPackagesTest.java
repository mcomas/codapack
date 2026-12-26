package coda.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import coda.gui.MenuStructureTest;

class RPackagesTest {

    @Test
    void findsNamespaceAndLibraryCalls() {
        String code = String.join("\n",
                "library(fpc)",
                "require('cluster')",
                "if (requireNamespace(\"MASS\", quietly = TRUE)) {}",
                "H = coda.base::coordinates(X, coda.base::ilr_basis(3))",
                "z = zCompositions:::internal()");
        assertEquals(Set.of("fpc", "cluster", "MASS", "coda.base", "zCompositions"),
                RPackages.packagesUsedBy(code));
    }

    @Test
    void ignoresCommentsAndBasePackages() {
        String code = String.join("\n",
                "# m1 = nnet::multinom(y ~ x)",
                "x = stats::var(y)  # library(ggplot2)",
                "utils::head(x)");
        assertEquals(Set.of(), RPackages.packagesUsedBy(code));
    }

    @Test
    void messageListsInstallCommand() {
        String message = RPackages.missingPackagesMessage(List.of("fpc", "coda.base"));
        assertTrue(message.contains("fpc, coda.base"));
        assertTrue(message.contains("install.packages(c(\"fpc\", \"coda.base\"))"));
    }

    /** Packages named in the helpers would be required by every R analysis. */
    @Test
    void helperFunctionsDoNotRequirePackages() throws IOException {
        assertEquals(Set.of(), RPackages.packagesUsedBy(
                MenuStructureTest.SCRIPTS_DIR.resolve(".cdp_helper_functions.R")));
    }

    @Test
    void installScriptCoversEveryPackageUsedByMenuScripts() throws IOException {
        Set<String> used = new TreeSet<>(RPackages.packagesUsedBy(
                MenuStructureTest.SCRIPTS_DIR.resolve(".cdp_helper_functions.R")));
        for (String script : MenuStructureTest.menuScripts()) {
            used.addAll(RPackages.packagesUsedBy(MenuStructureTest.SCRIPTS_DIR.resolve(script)));
        }

        String install = Files.readString(java.nio.file.Path.of("install_packages.R"), StandardCharsets.UTF_8);
        Matcher block = Pattern.compile("(?s)required_packages\\s*=\\s*c\\((.*?)\\)").matcher(install);
        assertTrue(block.find(), "required_packages not found in install_packages.R");
        Set<String> listed = new TreeSet<>();
        Matcher name = Pattern.compile("'([^']+)'").matcher(block.group(1).replaceAll("#.*", ""));
        while (name.find()) {
            listed.add(name.group(1));
        }

        used.removeAll(listed);
        assertTrue(used.isEmpty(), "Add to install_packages.R: " + used);
    }
}
