package coda.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;

/** Reads and combines menu definitions without changing the installed files. */
public final class UserExtensions {
    public static final String MENU_FILE = "menu.yaml";
    public static final String USER_PREFIX = "user:";
    public static final String USER_SUFFIX = " [user]";
    private static final Set<String> METHOD_FIELDS = Set.of(
        "id", "code", "script", "options", "controls", "testing", "textA", "textB");
    private static final Set<String> OPTIONS = Set.of(
        "groups", "2selectors", "all_variables", "only_categoric");
    private static final Pattern ID = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]*");

    public record Resources(Path script, Path help) { }
    public record Loaded(List<Object> menus, Map<String, Resources> resources) { }

    private UserExtensions() { }

    /** A template is created only in a new/empty folder, never over existing files. */
    public static void initialize(Path folder) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        Files.createDirectories(root);
        if (Files.exists(root.resolve(MENU_FILE))) return;
        try (var files = Files.list(root)) {
            if (files.findAny().isPresent()) {
                throw new IOException(root + ": no menu.yaml. Select an empty folder to create "
                    + "the example, or a folder containing an existing extension.");
            }
        }
        String[] names = {"menu.yaml", "Rscripts/cdp_group_center.R",
                          "Help/cdp_group_center.yaml", "README.md"};
        Map<String, byte[]> templates = new LinkedHashMap<>();
        for (String name : names) {
            try (InputStream input = UserExtensions.class.getResourceAsStream("/user-extensions/" + name)) {
                if (input == null) throw new IOException("Missing extension template: " + name);
                templates.put(name, input.readAllBytes());
            }
        }
        for (var entry : templates.entrySet()) {
            Path file = root.resolve(entry.getKey());
            Files.createDirectories(file.getParent());
            Files.write(file, entry.getValue(), java.nio.file.StandardOpenOption.CREATE_NEW);
        }
    }

    public static List<Object> readMenu(Path file) throws IOException {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object value = new Yaml(new SafeConstructor(options)).load(reader);
            if (!(value instanceof Map<?, ?> map) || map.size() != 1 ||
                !(map.get("CoDaPack Menu") instanceof List<?> list)) {
                throw new IOException(file + ": expected 'CoDaPack Menu:' containing a list of menus.");
            }
            return copyList(list);
        } catch (MarkedYAMLException error) {
            var mark = error.getProblemMark();
            String position = mark == null ? "" : ":" + (mark.getLine() + 1) + ":" + (mark.getColumn() + 1);
            throw new IOException(file + position + ": " + error.getProblem(), error);
        } catch (YAMLException error) {
            throw new IOException(file + ": " + error.getMessage(), error);
        }
    }

    /** Namespace IDs and validate all user entries before merging a fresh copy. */
    public static Loaded load(List<Object> installed, Path folder) throws IOException {
        List<Object> result = copyList(installed);
        if (folder == null) return new Loaded(result, Map.of());
        Path root = folder.toAbsolutePath().normalize();
        Path file = root.resolve(MENU_FILE);
        List<Object> user = readMenu(file);
        Map<String, Resources> resources = new LinkedHashMap<>();
        validateEntries(user, root, file, "CoDaPack Menu", true, new HashSet<>(), resources);
        merge(result, user, file, "CoDaPack Menu");
        Set<String> installedIds = new HashSet<>();
        collectIds(installed, installedIds);
        for (String id : resources.keySet()) {
            if (installedIds.contains(id)) throw new IOException(file + ": reserved method ID: " + id);
        }
        return new Loaded(result, Map.copyOf(resources));
    }

    private static void validateEntries(List<Object> entries, Path root, Path file, String path,
            boolean top, Set<String> ids, Map<String, Resources> resources) throws IOException {
        Set<String> names = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            Object value = entries.get(i);
            if (!top && "Separator".equals(value)) continue;
            if (!(value instanceof Map<?, ?> item) || item.size() != 1 ||
                !(item.keySet().iterator().next() instanceof String)) {
                fail(file, path + " / entry " + (i + 1), "expected a named menu or method");
                return;
            }
            String name = (String) item.keySet().iterator().next();
            if (name.isBlank()) fail(file, path, "menu names must not be empty");
            if (!names.add(name)) fail(file, path, "duplicate entry '" + name + "'");
            String current = path + " > " + name;
            Object definition = item.get(name);
            if (definition instanceof List<?> children) {
                validateEntries(castList(children), root, file, current, false, ids, resources);
            } else if (!top && definition instanceof Map<?, ?> method) {
                validateMethod(castMap(method), root, file, current, ids, resources);
                // Only the visible leaf name is marked; shared submenus retain their names.
                Map<String, Object> replacement = new LinkedHashMap<>();
                replacement.put(name + USER_SUFFIX, definition);
                entries.set(i, replacement);
            } else fail(file, current, top ? "a top-level menu must contain a list" : "expected a list or R method");
        }
    }

    private static void validateMethod(Map<String, Object> method, Path root, Path file, String path,
            Set<String> ids, Map<String, Resources> resources) throws IOException {
        for (String field : method.keySet())
            if (!METHOD_FIELDS.contains(field)) fail(file, path, "unknown method field '" + field + "'");
        String id = string(method.get("id"), file, path, "id");
        if (!ID.matcher(id).matches()) fail(file, path, "id must start with a letter and use only letters, digits, _, - or .");
        if (!ids.add(id)) fail(file, path, "duplicate user method id '" + id + "'");
        if (!"r".equals(method.get("code"))) fail(file, path, "user methods must declare code: r");
        String scriptName = string(method.get("script"), file, path, "script");
        if (!scriptName.endsWith(".R")) fail(file, path, "script must name an .R file inside Rscripts/");
        Path script = resource(root.resolve("Rscripts"), scriptName, file, path);
        Path help = resource(root.resolve("Help"), scriptName.substring(0, scriptName.length()-2) + ".yaml", file, path);
        String code = Files.readString(script, StandardCharsets.UTF_8);
        for (String function : List.of("cdp_check", "cdp_analysis")) {
            if (!Pattern.compile("(?m)^\\s*" + function + "\\s*(?:=|<-)\\s*function\\s*\\(").matcher(code).find())
                fail(file, path, script + ": must define " + function + "()");
        }
        // Help is parsed at activation, so broken help cannot break its dialog later.
        try (Reader reader = Files.newBufferedReader(help, StandardCharsets.UTF_8)) {
            Object parsed = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
            if (!(parsed instanceof Map<?, ?> page) || !(page.get("name") instanceof String) ||
                !(page.get("description") instanceof String)) fail(file, path, help + ": help needs name and description");
        } catch (YAMLException error) { fail(file, path, help + ": " + error.getMessage()); }
        List<String> options = new ArrayList<>();
        Object optionValue = method.getOrDefault("options", List.of());
        if (optionValue instanceof String option) options.add(option);
        else if (optionValue instanceof List<?> list) {
            for (Object option : list) options.add(string(option, file, path, "options"));
        } else fail(file, path, "options must be a list or string");
        for (String option : options)
            if (!OPTIONS.contains(option)) fail(file, path, "unknown option '" + option + "'");
        if (method.containsKey("testing") && !(method.get("testing") instanceof Boolean))
            fail(file, path, "testing must be true or false");
        for (String text : List.of("textA", "textB"))
            if (method.containsKey(text)) string(method.get(text), file, path, text);
        if (!(method.get("controls") instanceof List<?> controls)) {
            fail(file, path, "controls must be a list (use [] for none)");
            return;
        }
        validateControls(controls, options, file, path);
        String runtimeId = USER_PREFIX + id;
        method.put("id", runtimeId);
        resources.put(runtimeId, new Resources(script, help));
    }

    private static void validateControls(List<?> controls, List<String> options, Path file, String path) throws IOException {
        for (Object value : controls) {
            if (!(value instanceof Map<?, ?> control) || control.size() != 1) {
                fail(file, path, "each control must have one type"); return;
            }
            String type = string(control.keySet().iterator().next(), file, path, "control type");
            Object definition = control.get(type);
            if (definition instanceof String) {
                if (!Set.of("numeric", "string", "boolean", "data", "label").contains(type))
                    fail(file, path, "control '" + type + "' needs a mapping or is unsupported");
                continue;
            }
            if (!(definition instanceof Map<?, ?> fields)) {
                fail(file, path, "invalid definition for '" + type + "'"); return;
            }
            switch (type) {
                case "boolean" -> {
                    string(fields.get("label"), file, path, "boolean label");
                    if (!(fields.get("value") instanceof Boolean)) fail(file, path, "boolean value must be true or false");
                }
                case "numeric", "string", "data" -> {
                    string(fields.get("name"), file, path, type + " name");
                    if (!(fields.get("value") instanceof String) && !(fields.get("value") instanceof Number))
                        fail(file, path, type + " value must be text or a number");
                }
                case "select" -> {
                    string(fields.get("name"), file, path, "select name");
                    if (!(fields.get("values") instanceof List<?> values) || values.isEmpty())
                        fail(file, path, "select values must be a non-empty list");
                    else for (Object option : values)
                        if (!(option instanceof String) && !(option instanceof Number))
                            fail(file, path, "select values must be text or numbers");
                }
                case "basis" -> {
                    string(fields.get("name"), file, path, "basis name");
                    String selector = string(fields.get("selector"), file, path, "basis selector");
                    if (!Set.of("X", "Y").contains(selector)) fail(file, path, "basis selector must be X or Y");
                    if (selector.equals("Y") && !options.contains("2selectors"))
                        fail(file, path, "a Y basis requires the 2selectors option");
                }
                default -> fail(file, path, "unsupported control '" + type + "'");
            }
        }
    }

    private static Path resource(Path base, String name, Path file, String path) throws IOException {
        Path relative = Path.of(name);
        Path target = base.resolve(relative).normalize();
        if (relative.isAbsolute() || !target.startsWith(base.normalize()))
            fail(file, path, "resource must stay inside " + base);
        if (!Files.isRegularFile(target)) fail(file, path, "file not found: " + target);
        if (!target.toRealPath().startsWith(base.toRealPath()))
            fail(file, path, "resource must stay inside " + base);
        return target.toAbsolutePath();
    }

    private static void merge(List<Object> base, List<Object> user, Path file, String path) throws IOException {
        for (Object value : user) {
            if (value instanceof String) { base.add(value); continue; }
            Map<String, Object> item = castMap((Map<?, ?>) value);
            String name = item.keySet().iterator().next();
            Object definition = item.get(name);
            Map<String, Object> found = null;
            for (Object existing : base)
                if (existing instanceof Map<?, ?> map && map.containsKey(name)) found = castMap(map);
            if (found != null && definition instanceof List<?> children) {
                if (!(found.get(name) instanceof List<?>)) fail(file, path + " > " + name, "an existing method cannot become a submenu");
                merge(castList((List<?>) found.get(name)), castList(children), file, path + " > " + name);
            } else if (found != null) fail(file, path + " > " + name, "entry already exists");
            else base.add(item);
        }
    }

    private static String string(Object value, Path file, String path, String field) throws IOException {
        if (!(value instanceof String text) || text.isBlank()) {
            fail(file, path, field + " must be non-empty text"); return "";
        }
        return text;
    }
    private static void fail(Path file, String path, String message) throws IOException {
        throw new IOException(file + "\n" + path + ": " + message);
    }
    private static void collectIds(Object node, Set<String> ids) {
        if (node instanceof Map<?, ?> map) {
            if (map.get("id") instanceof String id) ids.add(id);
            map.values().forEach(value -> collectIds(value, ids));
        } else if (node instanceof List<?> list) list.forEach(value -> collectIds(value, ids));
    }
    private static List<Object> copyList(List<?> source) {
        List<Object> copy = new ArrayList<>();
        for (Object value : source) copy.add(copy(value));
        return copy;
    }
    private static Object copy(Object source) {
        if (source instanceof List<?> list) return copyList(list);
        if (source instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, value) -> result.put(String.valueOf(key), copy(value)));
            return result;
        }
        return source;
    }
    @SuppressWarnings("unchecked")
    private static List<Object> castList(List<?> list) { return (List<Object>) list; }
    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> map) { return (Map<String, Object>) map; }
}
