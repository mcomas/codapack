package coda.service;

import coda.DataFrame;
import coda.Variable;
import coda.Zero;
import coda.util.RScriptEngine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.rosuda.JRI.REXP;
import org.rosuda.JRI.RList;
import org.rosuda.JRI.RVector;

/** Imports bundled examples without attaching packages or changing the R workspace. */
public final class RPackageDatasetService {
    public static final List<String> PACKAGES = List.of("coda.base", "zCompositions");
    public record Dataset(String packageName, String name, String title, int rows, int columns) {
        public boolean hasDetectionLimits() {
            return packageName.equals("zCompositions") && name.equals("Water");
        }
    }
    private final RScriptEngine engine;
    private final String script;

    public RPackageDatasetService(RScriptEngine engine) throws IOException {
        if (engine == null) throw new IOException("R is not available.");
        this.engine = engine;
        try (var input = getClass().getResourceAsStream("/r/package_datasets.R")) {
            if (input == null) throw new IOException("The package dataset loader is missing.");
            // JRI's parser does not accept Windows CRLF in a multiline expression.
            script = new String(input.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace('\r', '\n');
        }
    }

    public List<Dataset> listDatasets(String packageName) throws IOException {
        checkPackage(packageName);
        RVector result = evaluate(packageName, "cdp_catalog(" + REXP.quoteString(packageName) + ")");
        List<Dataset> datasets = new ArrayList<>();
        for (int i = 0; i < result.size(); i++) {
            RList row = result.at(i).asList();
            datasets.add(new Dataset(packageName, row.at("name").asString(), row.at("title").asString(),
                row.at("rows").asInt(), row.at("columns").asInt()));
        }
        return List.copyOf(datasets);
    }

    public DataFrame importDataset(String packageName, String name, String tableName) throws IOException {
        checkPackage(packageName);
        if (name == null || name.isBlank()) throw new IOException("Select a dataset.");
        if (tableName == null || tableName.isBlank()) throw new IOException("Enter a table name.");
        RVector columns = evaluate(packageName,
            "cdp_import(" + REXP.quoteString(packageName) + ", " + REXP.quoteString(name) + ")");
        DataFrame data = new DataFrame(tableName.trim());
        try {
            for (int i = 0; i < columns.size(); i++) {
                RList column = columns.at(i).asList();
                String columnName = column.at("name").asString();
                Variable variable;
                if (column.at("numeric").asInt() == 1) {
                    variable = new Variable(columnName, column.at("values").asDoubleArray());
                    double[] limits = column.at("limits").asDoubleArray();
                    if (limits != null) applyDetectionLimits(variable, limits);
                } else {
                    String[] values = column.at("values").asStringArray();
                    int[] missing = column.at("missing").asIntArray();
                    for (int j = 0; j < missing.length; j++)
                        if (missing[j] != 0) values[j] = "na";
                    // Categorical columns use the existing "na" text convention;
                    // NonAvailable is a numeric element and cannot go in a text variable.
                    variable = new Variable(columnName, values);
                }
                data.add(variable);
            }
        } catch (DataFrame.DataFrameException error) {
            throw new IOException("Unable to import " + name + ": " + error.getMessage(), error);
        }
        return data;
    }

    static void applyDetectionLimits(Variable variable, double[] limits) throws IOException {
        if (limits.length != variable.size()) throw new IOException("Detection limit dimensions do not match the data.");
        for (int i = 0; i < limits.length; i++) {
            double limit = limits[i];
            if (!Double.isFinite(limit) || limit < 0 ||
                    (limit > 0 && !(variable.get(i) instanceof Zero)))
                throw new IOException("Detection limits must be finite, nonnegative and associated with zeros.");
        }
        for (int i = 0; i < limits.length; i++)
            if (limits[i] > 0) variable.set(i, new Zero(limits[i]));
    }

    private static void checkPackage(String name) throws IOException {
        if (!PACKAGES.contains(name)) throw new IOException("Select coda.base or zCompositions.");
    }

    private RVector evaluate(String packageName, String expression) throws IOException {
        String code = "local({\n" + script + "\ntryCatch({"
            + "if (!nzchar(system.file(package=" + REXP.quoteString(packageName) + "))) "
            + "stop('Package " + packageName + " is not installed. Install it from R before importing.');"
            + "list(result=" + expression + ")}, error=function(e) list(error=conditionMessage(e)))})";
        synchronized (engine) {
            REXP value = engine.eval(code);
            if (value == null || value.asList() == null) throw new IOException("R could not read the package data.");
            RList response = value.asList();
            if (response.at("error") != null) throw new IOException(response.at("error").asString());
            REXP result = response.at("result");
            if (result == null || result.asVector() == null) throw new IOException("R returned an invalid dataset response.");
            return result.asVector();
        }
    }
}
