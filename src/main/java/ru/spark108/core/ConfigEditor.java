package ru.spark108.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import static ru.spark108.core.ConfigurationJson.GSON;

/** The catalog contains only names. Values are fetched for one registered section at a time. */
public final class ConfigEditor {
    private static final int MAX_REQUEST = 30 * 1024;
    private static final int MAX_RESPONSE = 512 * 1024;

    private ConfigEditor() {
    }

    private static final class Request {
        String address;
        long revision = -1;
        String key;
        String json;
    }

    public static final class Response {
        public Map<String, String> files;
        public String address;
        public long revision;
        public String document;
        public Map<String, Collection<JsonPrimitive>> choices;
        public String error;

        public JsonObject values() {
            return GSON.fromJson(document, JsonObject.class);
        }
    }

    public static String request(String address, long revision, String key, String json) {
        Request request = new Request();
        request.address = address;
        request.revision = revision;
        request.key = key;
        request.json = json;
        String text = GSON.toJson(request);
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST) {
            throw new IllegalArgumentException("Слишком большой запрос. Измените отдельное поле.");
        }
        return text;
    }

    public static Response decode(String text) {
        return GSON.fromJson(text, Response.class);
    }

    static String catalog(Function<String, String> modName) {
        Response result = new Response();
        result.files = new LinkedHashMap<>();
        for (ConfigurationSection section : ConfigManager.registeredSections()) {
            result.files.put(section.address(), modName.apply(section.getModId()));
        }
        return encode(result);
    }

    static String handle(boolean allowed, String message) {
        if (!allowed) {
            return error("Нет прав на управление настройками.");
        }
        if (message.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST) {
            return error("Слишком большой запрос.");
        }
        Request request;
        ConfigurationSection section;
        try {
            request = GSON.fromJson(message, Request.class);
            if (request == null || request.address == null) {
                return error("Не указан файл настроек.");
            }
            String[] path = request.address.split("\\.", -1);
            section = path.length == 3 ? ConfigManager.get(path[1], path[2], path[0]) : null;
        } catch (RuntimeException invalid) {
            return error("Некорректный запрос.");
        }
        if (section == null) {
            return error("Файл не зарегистрирован.");
        }
        if (request.json != null) {
            JsonElement value;
            try {
                value = parseEdit(request.json);
            } catch (IOException | RuntimeException invalid) {
                return error("Ошибка JSON. " + invalid.getMessage());
            }
            try {
                section.edit(request.revision, request.key, value);
            } catch (IllegalArgumentException invalid) {
                return error(invalid.getMessage());
            } catch (IOException failure) {
                return error("Сервер не смог записать файл.");
            }
        }

        Response result = new Response();
        result.address = section.address();
        synchronized (section) {
            result.revision = section.revision();
            result.document = section.document();
        }
        result.choices = new LinkedHashMap<>();
        for (String key : section.getKeys()) {
            result.choices.put(key, section.valueChoices(key));
        }
        return encode(result);
    }

    // Gson normally keeps the last occurrence of a duplicate key. Reject ambiguous edits
    // and bound nesting before any recursive validation or pretty-printing on the server.
    private static JsonElement parseEdit(String json) throws IOException {
        JsonReader input = new JsonReader(new StringReader("[" + json + "]"));
        input.beginArray();
        JsonElement value = readValue(input, 0);
        input.endArray();
        if (input.peek() != JsonToken.END_DOCUMENT) {
            throw new IOException("Ожидалось одно значение.");
        }
        return value;
    }

    private static JsonElement readValue(JsonReader input, int depth) throws IOException {
        if (depth > 64) {
            throw new IOException("Слишком много уровней вложенности.");
        }
        switch (input.peek()) {
            case BEGIN_OBJECT:
                JsonObject object = new JsonObject();
                input.beginObject();
                while (input.hasNext()) {
                    String key = input.nextName();
                    if (object.has(key)) {
                        throw new IOException("Повторяется ключ " + key);
                    }
                    object.add(key, readValue(input, depth + 1));
                }
                input.endObject();
                return object;
            case BEGIN_ARRAY:
                JsonArray array = new JsonArray();
                input.beginArray();
                while (input.hasNext()) {
                    array.add(readValue(input, depth + 1));
                }
                input.endArray();
                return array;
            default:
                return GSON.getAdapter(JsonElement.class).read(input);
        }
    }

    private static String encode(Response result) {
        String text = GSON.toJson(result);
        return text.getBytes(StandardCharsets.UTF_8).length <= MAX_RESPONSE
                ? text : error("Слишком много данных для редактора.");
    }

    private static String error(String message) {
        Response result = new Response();
        result.error = message;
        return GSON.toJson(result);
    }
}
