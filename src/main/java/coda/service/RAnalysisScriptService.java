package coda.service;

import java.nio.file.Paths;
import java.nio.file.Path;

import coda.gui.CoDaPackConf;
import coda.util.RScriptEngine;

public final class RAnalysisScriptService {

    private RAnalysisScriptService() {
    }

    // Keep the script orchestration in one place so dialog classes can focus on
    // collecting inputs and rendering outputs.
    public static String prepareAnalysis(RScriptEngine engine, String scriptFile, int plotWidth, int plotHeight) {
        return prepareAnalysis(engine, Paths.get(CoDaPackConf.rScriptPath, ".cdp_helper_functions.R"),
                Paths.get(CoDaPackConf.rScriptPath, scriptFile), plotWidth, plotHeight);
    }

    public static String prepareAnalysis(RScriptEngine engine, Path helper, Path script, int plotWidth, int plotHeight) {
        String sourceError = source(engine, helper);
        if (sourceError != null) return sourceError;
        sourceError = source(engine, script);
        if (sourceError != null) return sourceError;

        var checked = engine.eval("tryCatch({x <- cdp_check(); "
                + "if (!is.null(x) && (!is.character(x) || length(x) != 1L)) "
                + "stop('cdp_check() must return NULL or one error message'); x}, "
                + "error = function(e) conditionMessage(e))");
        if (checked == null) return "Unable to validate the analysis inputs.";
        String checkError = checked.asString();
        if (checkError != null) {
            return checkError;
        }

        engine.eval(String.format("PLOT_WIDTH = %d/72", plotWidth));
        engine.eval(String.format("PLOT_HEIGTH = %d/72", plotHeight));
        return null;
    }

    private static String source(RScriptEngine engine, Path file) {
        // Transfer paths as R strings instead of interpolating them into code:
        // user folders may contain quotes, spaces or non-ASCII characters.
        engine.assign(".cdp_source_path", file.toAbsolutePath().toString());
        var result = engine.eval("tryCatch({source(.cdp_source_path, encoding='UTF-8'); NULL}, "
                + "error = function(e) conditionMessage(e))");
        engine.eval("rm(.cdp_source_path)");
        String error = result == null ? "R could not read the file" : result.asString();
        return error == null ? null : "Error reading " + file + ":\n" + error;
    }

    public static String runAnalysis(RScriptEngine engine) {
        engine.eval("error = tryCatch({cdp_res <- cdp_analysis(); "
                + "if (!is.list(cdp_res) || !all(c('text','dataframe','graph','new_data') %in% names(cdp_res))) "
                + "stop('cdp_analysis() must return a list with text, dataframe, graph and new_data'); "
                + "NULL}, error = function(e) conditionMessage(e))");
        String[] errorMessage = engine.eval("error").asStringArray();
        if (errorMessage != null) {
            return String.format("Error when running the analysis: %s", String.join("\n", errorMessage));
        }
        return null;
    }
}
