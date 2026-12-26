package ru.spark108.core.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import ru.spark108.core.ConfigEditor;
import ru.spark108.core.ConfigurationSection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Client-side state. Never consult the client's local configuration registry. */
final class ConfigBrowser {
    static final class Row {
        final String id;
        final String title;
        final String detail;

        Row(String id, String title, String detail) {
            this.id = id;
            this.title = title;
            this.detail = detail;
        }
    }

    private final List<Row> catalog = new ArrayList<>();
    final List<Row> files = new ArrayList<>();
    final List<Row> fields = new ArrayList<>();
    final List<JsonPrimitive> choices = new ArrayList<>();
    String address;
    String key;
    private String initial = "";
    String draft = "";
    String status = "";
    boolean error;
    boolean pending;
    boolean raw;
    private boolean plainString;
    private ConfigEditor.Response file;
    private JsonObject values;

    ConfigBrowser(Map<String, String> names) {
        names.forEach((id, name) -> {
            String[] path = id.split("\\.");
            String root = ConfigurationSection.DEFAULT_ROOT.equals(path[0]) ? "" : "  [" + path[0] + "]";
            catalog.add(new Row(id, name, path[2] + ".json" + root));
        });
        catalog.sort(Comparator.comparing((Row row) -> row.title, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(row -> row.detail).thenComparing(row -> row.id));
        files.addAll(catalog);
    }

    void filter(String input) {
        String query = input.trim().toLowerCase(Locale.ROOT);
        files.clear();
        for (Row row : catalog) {
            String text = row.title + " " + row.detail + " " + row.id;
            if (text.toLowerCase(Locale.ROOT).contains(query)) {
                files.add(row);
            }
        }
    }

    boolean loaded() {
        return file != null;
    }

    boolean editing() {
        return raw || key != null;
    }

    boolean dirty() {
        return !initial.equals(draft);
    }

    void setDraft(String text) {
        if (!text.equals(draft)) {
            draft = text;
            error = false;
            status = "";
        }
    }

    String open(String id) {
        address = id;
        file = null;
        fields.clear();
        cancel();
        pending = true;
        status = "Загрузка...";
        return ConfigEditor.request(id, -1, null, null);
    }

    String save() {
        String json = plainString ? new JsonPrimitive(draft).toString() : draft;
        String request = ConfigEditor.request(address, file.revision, key, json);
        pending = true;
        error = false;
        status = "Сохранение...";
        return request;
    }

    void fail(String message) {
        pending = false;
        error = true;
        status = message;
    }

    void receive(ConfigEditor.Response response) {
        if (response.error != null) {
            fail(response.error);
            return;
        }
        boolean saved = editing();
        boolean showDocument = raw;
        pending = false;
        file = response;
        values = file.values();
        fields.clear();
        for (String name : file.choices.keySet()) {
            JsonElement value = values.get(name);
            fields.add(new Row(name, name, isString(value) ? value.getAsString() : value.toString()));
        }
        cancel();
        if (showDocument) {
            edit(null);
        }
        if (saved) {
            status = "Сохранено";
        }
    }

    void cancel() {
        choices.clear();
        key = null;
        raw = false;
        plainString = false;
        initial = draft = "";
        error = false;
        status = "";
    }

    void edit(String name) {
        cancel();
        key = name;
        raw = name == null;
        if (raw) {
            initial = literal(file.document);
        } else {
            choices.addAll(file.choices.get(name));
            JsonElement value = values.get(name);
            plainString = choices.isEmpty() && isString(value) && !value.getAsString().contains("§");
            initial = plainString ? value.getAsString() : literal(value.toString());
        }
        draft = initial;
    }

    void cycle() {
        int index = 0;
        while (index < choices.size() && !literal(choices.get(index).toString()).equals(draft)) {
            index++;
        }
        int next = index == choices.size() ? 0 : (index + 1) % choices.size();
        setDraft(literal(choices.get(next).toString()));
    }

    static String literal(String text) {
        return text.replace("§", "\\u00a7");
    }

    private static boolean isString(JsonElement element) {
        return element.isJsonPrimitive() && element.getAsJsonPrimitive().isString();
    }
}
