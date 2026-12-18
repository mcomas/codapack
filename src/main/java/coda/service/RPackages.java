package coda.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.rosuda.JRI.REXP;

import coda.util.RScriptEngine;

/**
 * Finds the R packages a CoDaPack R script needs and which of them are not
 * installed, so that a missing package is reported clearly before the
 * analysis runs instead of failing inside R.
 */
public final class RPackages {

    private static final Pattern NAMESPACE_CALL =
            Pattern.compile("\\b([A-Za-z][A-Za-z0-9.]*[A-Za-z0-9]):::?");
    private static final Pattern LIBRARY_CALL =
            Pattern.compile("\\b(?:library|require|requireNamespace)\\(\\s*['\"]?([A-Za-z][A-Za-z0-9.]*[A-Za-z0-9])");

    // Packages shipped with every R installation.
    private static final Set<String> BASE_PACKAGES = Set.of(
            "base", "compiler", "datasets", "graphics", "grDevices", "grid",
            "methods", "parallel", "splines", "stats", "stats4", "tcltk",
            "tools", "utils");

    private RPackages() {
    }

    /** Non-base packages used through pkg::fun, library(), require() or requireNamespace(). */
    public static Set<String> packagesUsedBy(String code) {
        Set<String> packages = new TreeSet<>();
        for (String line : code.split("\\R")) {
            int comment = line.indexOf('#');
            String statement = comment >= 0 ? line.substring(0, comment) : line;
            collect(NAMESPACE_CALL.matcher(statement), packages);
            collect(LIBRARY_CALL.matcher(statement), packages);
        }
        packages.removeAll(BASE_PACKAGES);
        return packages;
    }

    public static Set<String> packagesUsedBy(Path script) throws IOException {
        return packagesUsedBy(Files.readString(script, StandardCharsets.UTF_8));
    }

    private static void collect(Matcher matcher, Set<String> packages) {
        while (matcher.find()) {
            packages.add(matcher.group(1));
        }
    }

    /** The packages in {@code packages} that are not installed in the running R session. */
    public static List<String> missingPackages(RScriptEngine re, Collection<String> packages) {
        if (packages.isEmpty()) {
            return List.of();
        }
        String vector = packages.stream()
                .map(p -> "'" + p + "'")
                .collect(Collectors.joining(",", "c(", ")"));
        REXP result = re.eval("local({p <- " + vector
                + "; p[!nzchar(vapply(p, function(x) system.file(package = x), ''))]})");
        if (result == null) {
            // The check itself failed; let the analysis report its own error.
            return List.of();
        }
        String[] missing = result.asStringArray();
        return missing == null ? List.of() : new ArrayList<>(List.of(missing));
    }

    public static String missingPackagesMessage(List<String> missing) {
        String quoted = missing.stream()
                .map(p -> "\"" + p + "\"")
                .collect(Collectors.joining(", "));
        return String.format(
                "This analysis needs R packages that are not installed: %s.%n%n"
                + "Install them from R with:%ninstall.packages(c(%s))",
                String.join(", ", missing), quoted);
    }
}
