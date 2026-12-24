package coda.service;

import coda.DataFrame;
import coda.NonAvailable;
import coda.Variable;
import coda.util.RScriptEngine;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/** Real JRI checks, runnable headless and against the installed application. */
public final class CalculateVariablesSmoke {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static void close(double actual, double expected) {
        require(Math.abs(actual - expected) < 1e-10, "Unexpected numeric value: " + actual);
    }
    private static void rejected(CalculateVariablesService service, DataFrame frame, String[] selected,
                                 String expression, String names) throws Exception {
        List<String> before = List.copyOf(frame.getNames());
        try { service.calculate(frame, selected, expression, names); throw new AssertionError("Invalid calculation accepted: " + expression); }
        catch (IOException expected) { require(!expected.getMessage().isBlank(), "Missing R error message"); }
        require(before.equals(frame.getNames()), "Failed calculation changed the table");
    }

    public static void run(RScriptEngine engine) throws Exception {
        String[] globalNames = { "x1", "data", "Si", ".cdp_expr" };
        for (String name : globalNames) require(engine.eval("as.integer(exists("
                + org.rosuda.JRI.REXP.quoteString(name) + ", .GlobalEnv, inherits=FALSE))").asInt() == 0,
                "Run calculation smoke checks before creating analysis inputs");
        engine.eval("{x1 <- 999; data <- 'sentinel'; Si <- -123; .cdp_expr <- 'keep'}");
        String[] globals = engine.eval("ls(.GlobalEnv, all.names=TRUE)").asStringArray();
        try {
            DataFrame frame = new DataFrame("Source");
            frame.add(new Variable("Si", new double[] { 1, 2, Double.NaN }));
            frame.add(new Variable("Al", new double[] { 2, 4, 8 }));
            frame.add(new Variable("Country", new String[] { "France", "Spain", "na" }));
            frame.add(new Variable("Organic matter", new double[] { 3, 6, 9 }));
            frame.add(new Variable("x1", new double[] { 10, 20, 30 }));
            frame.add(new Variable("data", new double[] { 7, 8, 9 }));
            frame.add(new Variable("odd'name", new String[] { "a", "b", "c" }));
            frame.add(new Variable("short", new String[] { "x", "y" }));
            frame.add(new Variable("Sil\u00edci", new double[] { 4, 5, 6 }));
            String[] selected = { "Si", "Country", "Al", "Organic matter", "x1", "data", "odd'name", "short" };
            CalculateVariablesService service = new CalculateVariablesService(engine);
            int originalColumns = frame.size();
            var result = service.calculate(frame, selected,
                    "list(ignored=Si/Al, again=ifelse(Country == 'France', 'F', 'O'), "
                    + "f=factor(Country), b=is.na(Si), c=mean(Al))",
                    "ratio, label, factor_result, logical_result, constant");
            require(frame.size() == originalColumns, "Evaluation imported columns before validation completed");
            require(result.variables().stream().map(Variable::getName).toList().equals(
                    List.of("ratio", "label", "factor_result", "logical_result", "constant")), "Result names were not ignored");
            close(result.variables().get(0).getNumericalData()[0], 0.5);
            require(result.variables().get(0).get(2) instanceof NonAvailable, "Numeric missing value lost");
            require(Arrays.equals(result.variables().get(1).getTextData(), new String[] { "F", "O", "na" }), "Mixed categorical output failed");
            require(Arrays.equals(result.variables().get(2).getTextData(), frame.get("Country").getTextData()), "Factor labels or missing values lost");
            require(Arrays.equals(result.variables().get(3).getTextData(), new String[] { "FALSE", "FALSE", "TRUE" }), "Logical output was not categorical");
            for (double value : result.variables().get(4).getNumericalData()) close(value, 14.0 / 3);

            var bindings = service.calculate(frame, selected,
                    "list(x1, data[['x1']], data[['data']], `Organic matter`, data[[\"odd'name\"]], data[['short']])",
                    "position, original, reserved, organic, quoted, padded").variables();
            close(bindings.get(0).getNumericalData()[0], 1);
            close(bindings.get(1).getNumericalData()[0], 10);
            close(bindings.get(2).getNumericalData()[0], 7);
            close(bindings.get(3).getNumericalData()[0], 3);
            require(Arrays.equals(bindings.get(4).getTextData(), new String[] { "a", "b", "c" }), "Quoted source name failed");
            require(Arrays.equals(bindings.get(5).getTextData(), new String[] { "x", "y", "na" }), "Short column was recycled rather than padded");
            var local = service.calculate(frame, selected, "tmp <- x1*2; list(tmp, Country)", "twice, country_copy");
            require(local.variables().size() == 2, "Local expression failed");
            require(engine.eval("as.integer(exists('tmp', .GlobalEnv, inherits=FALSE))").asInt() == 0, "Local assignment leaked");
            var unicode = service.calculate(frame, new String[] { "Sil\u00edci" }, "`Sil\u00edci` + 1", "accented_source");
            close(unicode.variables().get(0).getNumericalData()[0], 5);

            for (String invalid : List.of("list(Si, 1:2)", "matrix(1:6,3,2)", "list(Si, list(1,2,3))",
                    "list(Si, 1+2i)", "list(Si, Sys.Date())", "list(Si, numeric(0))"))
                rejected(service, frame, selected, invalid, "first, second");
            rejected(service, frame, selected, "unknown_variable + 1", "bad");
            rejected(service, frame, selected, "matrix(1:3, 3, 1)", "matrix_result");
            rejected(service, frame, selected, "list()", "empty_result");
            rejected(service, frame, selected, "Si + (", "bad");
            rejected(service, frame, selected, "list(Si, Al)", "one");
            rejected(service, frame, selected, "Si", "");
            rejected(service, frame, selected, "Si", "Country");
            rejected(service, frame, selected, "stop('expression must not run')", "if");

            var dataFrameResult = service.calculate(frame, selected,
                    "data.frame(internal_a=Si+1, internal_b=Country)", "number_copy, text_copy");
            dataFrameResult.addTo(frame);
            require(frame.containsKey("number_copy") && frame.containsKey("text_copy")
                    && !frame.containsKey("internal_a"), "Data-frame output used internal names");
            for (String invariant : List.of("x1 == 999", "identical(data, 'sentinel')", "Si == -123", ".cdp_expr == 'keep'")) {
                require(engine.eval("as.integer(" + invariant + ")").asInt() == 1,
                        "Calculation changed an existing R object: " + invariant);
            }
            require(Arrays.equals(globals, engine.eval("ls(.GlobalEnv, all.names=TRUE)").asStringArray()), "Calculation left temporary R objects");
            System.out.println("PASS: mixed calculations, aliases and names, scalar expansion, missing values, validation, atomic import and R workspace preservation.");
        } finally {
            engine.eval("rm(list=c('x1','data','Si','.cdp_expr'), envir=.GlobalEnv)");
        }
    }

    public static void main(String[] args) throws Exception {
        RScriptEngine engine = new RScriptEngine(new String[] { "--vanilla", "--no-save" }, false, null);
        try {
            require(engine.waitForR(), "R could not initialize");
            run(engine);
        } finally { engine.end(); }
    }
}
