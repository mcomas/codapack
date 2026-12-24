package coda.service;

import coda.DataFrame;
import coda.Variable;
import coda.util.RScriptEngine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.rosuda.JRI.REXP;
import org.rosuda.JRI.RList;
import org.rosuda.JRI.RVector;
import org.rosuda.JRI.Rengine;

/** Evaluates mixed-column calculations in a private R environment. */
public final class CalculateVariablesService {
    private final RScriptEngine engine;
    private final String script;

    public record Result(int rows, List<Variable> variables) {
        public Result { variables = List.copyOf(variables); }

        public void addTo(DataFrame frame) throws IOException {
            if (frame.getMaxVariableLength() != rows)
                throw new IOException("The table changed while calculating. Run the expression again.");
            for (Variable variable : variables)
                if (variable.size() != rows) throw new IOException("The calculated columns have invalid lengths.");
            try { frame.addVariables(variables); }
            catch (DataFrame.DataFrameException error) { throw new IOException(error.getMessage(), error); }
        }
    }

    public CalculateVariablesService(RScriptEngine engine) throws IOException {
        if (engine == null) throw new IOException("R is not available.");
        this.engine = engine;
        try (var input = getClass().getResourceAsStream("/r/calculate_variables.R")) {
            if (input == null) throw new IOException("The variable calculator is missing.");
            script = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("\r\n", "\n").replace('\r', '\n');
        }
    }

    public static List<String> parseNames(String text, DataFrame frame) throws IOException {
        if (text == null || text.isBlank()) throw new IOException("Enter the new variable names.");
        List<String> names = Arrays.stream(text.split(",", -1)).map(String::strip).toList();
        var seen = new HashSet<String>();
        for (String name : names) {
            if (name.isEmpty()) throw new IOException("Every output variable needs a name; separate names with commas.");
            if (!seen.add(name)) throw new IOException("Duplicate output name: " + name);
            if (frame.containsKey(name)) throw new IOException("A variable named '" + name + "' already exists.");
        }
        return names;
    }

    public Result calculate(DataFrame frame, String[] selected, String expression, String namesText) throws IOException {
        List<String> names = parseNames(namesText, frame);
        if (expression == null || expression.isBlank()) throw new IOException("Enter an R expression.");
        if (selected.length == 0) throw new IOException("Select at least one variable.");
        if (new HashSet<>(Arrays.asList(selected)).size() != selected.length)
            throw new IOException("The selected variables contain duplicates.");
        int rows = frame.getMaxVariableLength();
        if (rows == 0) throw new IOException("The table has no rows.");
        List<Object> columns = new ArrayList<>();
        for (String name : selected) {
            Variable variable = frame.get(name);
            if (variable == null) throw new IOException("The selected variable no longer exists: " + name);
            if (variable.isNumeric()) columns.add(variable.getNumericalData());
            else {
                String[] values = variable.getTextData();
                for (int i = 0; i < values.length; i++) if (values[i] == null) values[i] = "na";
                columns.add(values);
            }
        }

        synchronized (engine) {
            boolean locked = engine.getRsync().safeLock();
            try {
                long environment = evaluate("base::new.env(parent=base::parent.env(base::globalenv()))",
                        engine.rniSpecialObject(Rengine.SO_GlobalEnv));
                engine.rniProtect(environment);
                try {
                    assign(".cdp_sources", engine.rniPutStringArray(selected), environment);
                    assign(".cdp_names", engine.rniPutStringArray(names.toArray(String[]::new)), environment);
                    assign(".cdp_expression", engine.rniPutString(expression), environment);
                    assign(".cdp_rows", engine.rniPutIntArray(new int[] { rows }), environment);
                    List<String> inputNames = new ArrayList<>();
                    for (int i = 0; i < columns.size(); i++) {
                        String inputName = ".cdp_input_" + i;
                        Object values = columns.get(i);
                        long pointer = values instanceof double[] numeric
                                ? engine.rniPutDoubleArray(numeric) : engine.rniPutStringArray((String[])values);
                        assign(inputName, pointer, environment);
                        inputNames.add(inputName);
                    }
                    String code = "{\n" + script + "\ntryCatch(list(columns=cdp_calculate_variables(list("
                            + String.join(",", inputNames) + "), .cdp_sources, .cdp_expression, .cdp_names, .cdp_rows)), "
                            + "error=function(e) list(error=conditionMessage(e)))\n}";
                    long pointer = evaluate(code, environment);
                    engine.rniProtect(pointer);
                    try { return decode(new REXP(engine, pointer), names, rows); }
                    finally { engine.rniUnprotect(1); }
                } finally { engine.rniUnprotect(1); }
            } finally {
                if (locked) engine.getRsync().unlock();
            }
        }
    }

    private Result decode(REXP value, List<String> names, int rows) throws IOException {
        RList response = value.asList();
        if (response == null) throw new IOException("R returned an invalid calculation result.");
        if (response.at("error") != null) throw new IOException(response.at("error").asString());
        REXP data = response.at("columns");
        RVector columns = data == null ? null : data.asVector();
        if (columns == null || columns.size() != names.size())
            throw new IOException("The number of returned columns does not match the names field.");
        List<Variable> variables = new ArrayList<>();
        for (int i = 0; i < columns.size(); i++) {
            RList column = columns.at(i).asList();
            if (column == null) throw new IOException("R returned an invalid column.");
            if (column.at("numeric").asInt() == 1) {
                double[] values = column.at("values").asDoubleArray();
                if (values == null || values.length != rows) throw new IOException("Invalid numeric output length.");
                variables.add(new Variable(names.get(i), values));
            } else {
                String[] values = column.at("values").asStringArray();
                int[] missing = column.at("missing").asIntArray();
                if (values == null || missing == null || values.length != rows || missing.length != rows)
                    throw new IOException("Invalid categorical output length.");
                for (int j = 0; j < rows; j++) if (missing[j] != 0) values[j] = "na";
                variables.add(new Variable(names.get(i), values));
            }
        }
        return new Result(rows, variables);
    }

    private void assign(String name, long value, long environment) throws IOException {
        if (value == 0) throw new IOException("R could not receive the selected data.");
        engine.rniProtect(value);
        try {
            if (!engine.rniAssign(name, value, environment)) throw new IOException("R could not receive the selected data.");
        } finally { engine.rniUnprotect(1); }
    }

    private long evaluate(String code, long environment) throws IOException {
        long parsed = engine.rniParse(code, 1);
        if (parsed == 0) throw new IOException("R could not parse the calculation.");
        engine.rniProtect(parsed);
        try {
            long value = engine.rniEval(parsed, environment);
            if (value == 0) throw new IOException("R could not evaluate the calculation.");
            return value;
        } finally { engine.rniUnprotect(1); }
    }
}
