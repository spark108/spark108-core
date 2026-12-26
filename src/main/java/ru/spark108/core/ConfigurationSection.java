package ru.spark108.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static ru.spark108.core.ConfigurationJson.GSON;

public final class ConfigurationSection {
    public static final String DEFAULT_FILE_NAME = "config";
    public static final String DEFAULT_ROOT = "spark108";
    private static final Pattern PATH_PART = Pattern.compile("[a-zA-Z0-9_-]+");
    private static final Pattern WINDOWS_DEVICE_NAME = Pattern.compile("(?i)CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]");
    private static final Logger LOGGER = LogManager.getLogger(Spark108Core.MOD_ID);
    private static final List<JsonPrimitive> BOOLEAN_CHOICES = Collections.unmodifiableList(
            Arrays.asList(new JsonPrimitive(true), new JsonPrimitive(false)));

    private final String modId;
    private final String fileName;
    private final String root;
    private final Map<String, Field> fields = new LinkedHashMap<>();
    private final CopyOnWriteArrayList<Consumer<ConfigurationSection>> listeners = new CopyOnWriteArrayList<>();
    private Path file;
    private JsonObject values;
    private long revision;

    public ConfigurationSection(String modId) {
        this(modId, DEFAULT_FILE_NAME);
    }

    public ConfigurationSection(String modId, String fileName) {
        this(modId, fileName, DEFAULT_ROOT);
    }

    public ConfigurationSection(String modId, String fileName, String root) {
        this.modId = validatePathPart("mod id", modId);
        this.fileName = validatePathPart("file name", fileName);
        this.root = validatePathPart("root", root);
    }

    public String getModId() {
        return modId;
    }

    public String getFileName() {
        return fileName;
    }

    public String getRoot() {
        return root;
    }

    /** Declares a field and its default value before registration. */
    public synchronized ConfigurationSection add(String key, Object defaultValue) {
        if (file != null) {
            throw new IllegalStateException("Configuration fields are fixed after registration.");
        }
        if (key == null || key.isEmpty() || key.codePoints().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("A configuration key must be nonempty and contain no whitespace.");
        }
        if (fields.containsKey(key)) {
            throw new IllegalArgumentException("Configuration field already declared: " + key);
        }
        fields.put(key, new Field(defaultValue));
        return this;
    }

    public synchronized Set<String> getKeys() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(fields.keySet()));
    }

    /** Returns a detached JSON value for a declared field. */
    public JsonElement get(String key) {
        return get(key, JsonElement.class);
    }

    public synchronized <T> T get(String key, Class<T> type) {
        return GSON.fromJson(jsonValue(key), type);
    }

    /** Reads a field as a generic type, for example a Gson TypeToken's type. */
    public synchronized <T> T get(String key, Type type) {
        return GSON.fromJson(jsonValue(key), type);
    }

    /** Runs after a successful set, reset or reload. Registering a section does not call listeners. */
    public void addChangeListener(Consumer<ConfigurationSection> listener) {
        listeners.addIfAbsent(Objects.requireNonNull(listener, "listener"));
    }

    public void removeChangeListener(Consumer<ConfigurationSection> listener) {
        listeners.remove(listener);
    }

    static String validatePathPart(String label, String value) {
        if (value == null || !PATH_PART.matcher(value).matches() || WINDOWS_DEVICE_NAME.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid " + label + ". Use letters A-Z, digits, underscores or hyphens.");
        }
        return value;
    }

    String address() {
        return root + "." + modId + "." + fileName;
    }

    synchronized Collection<JsonPrimitive> valueChoices(String key) {
        Field field = fields.get(key);
        return field == null ? Collections.emptyList() : field.valueChoices();
    }

    synchronized String defaultValue(String key) {
        return GSON.toJson(requireField(key).defaultValue);
    }

    synchronized void register(Path path) throws IOException {
        values = load(path);
        file = path;
    }

    void reload() throws IOException {
        synchronized (this) {
            values = load(file);
            revision++;
        }
        notifyListeners();
    }

    synchronized long revision() {
        return revision;
    }

    synchronized String document() {
        return ConfigurationJson.PRETTY_GSON.toJson(values);
    }

    /** A null key edits the document. Never partially apply a multi-field edit. */
    void edit(long expectedRevision, String key, JsonElement value) throws IOException {
        synchronized (this) {
            if (revision != expectedRevision) {
                throw new IllegalArgumentException("Настройки изменились. Откройте файл заново.");
            }
            if (key != null) {
                validateEdit(key, value);
                saveValue(key, value);
            } else {
                if (!value.isJsonObject()) {
                    throw new IllegalArgumentException("Нужен JSON-объект.");
                }
                JsonObject updated = value.getAsJsonObject();
                for (Map.Entry<String, JsonElement> entry : values.entrySet()) {
                    String name = entry.getKey();
                    if (!updated.has(name)) {
                        throw new IllegalArgumentException("Отсутствует поле " + name);
                    }
                    if (fields.containsKey(name)) {
                        validateEdit(name, updated.get(name));
                    } else if (!GSON.toJson(entry.getValue()).equals(GSON.toJson(updated.get(name)))) {
                        throw new IllegalArgumentException("Поле не зарегистрировано: " + name);
                    }
                }
                if (values.entrySet().size() != updated.entrySet().size()) {
                    throw new IllegalArgumentException("Добавлять поля нельзя.");
                }
                save(updated);
            }
        }
        notifyListeners();
    }

    private void validateEdit(String key, JsonElement value) {
        try {
            requireField(key).validate(key, value);
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("Проверьте значение и тип поля «" + key + "».", failure);
        }
    }

    void set(String key, String input) throws IOException {
        synchronized (this) {
            Field field = requireField(key);
            JsonElement value;
            try {
                value = field.isString() && !input.startsWith("\"")
                        ? new JsonPrimitive(input) : ConfigurationJson.parse(input);
            } catch (IOException failure) {
                throw new IllegalArgumentException("Invalid JSON for " + key + ".", failure);
            }
            field.validate(key, value);
            saveValue(key, value);
        }
        notifyListeners();
    }

    void reset(String key) throws IOException {
        synchronized (this) {
            saveValue(key, requireField(key).defaultValue);
        }
        notifyListeners();
    }

    private void saveValue(String key, JsonElement value) throws IOException {
        JsonObject updated = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : values.entrySet()) {
            updated.add(entry.getKey(), entry.getValue());
        }
        updated.add(key, value);
        save(updated);
    }

    private void save(JsonObject updated) throws IOException {
        ConfigurationJson.write(file, updated);
        values = updated;
        revision++;
    }

    private JsonObject load(Path path) throws IOException {
        JsonObject loaded;
        boolean missing = false;
        try {
            loaded = ConfigurationJson.read(path);
        } catch (NoSuchFileException missingFile) {
            loaded = new JsonObject();
            missing = true;
        }
        for (Map.Entry<String, Field> entry : fields.entrySet()) {
            String key = entry.getKey();
            Field field = entry.getValue();
            if (loaded.has(key)) {
                try {
                    field.validate(key, loaded.get(key));
                } catch (IllegalArgumentException invalid) {
                    throw new IOException(invalid.getMessage(), invalid);
                }
            } else {
                loaded.add(key, field.defaultValue);
            }
        }
        if (missing) {
            ConfigurationJson.write(path, loaded);
        }
        return loaded;
    }

    private Field requireField(String key) {
        Field field = fields.get(key);
        if (field == null) {
            throw new IllegalArgumentException("Unknown configuration key: " + key);
        }
        return field;
    }

    private String jsonValue(String key) {
        Field field = requireField(key);
        return GSON.toJson(values == null ? field.defaultValue : values.get(key));
    }

    private void notifyListeners() {
        for (Consumer<ConfigurationSection> listener : listeners) {
            try {
                listener.accept(this);
            } catch (RuntimeException failure) {
                LOGGER.error("Configuration listener failed for " + address(), failure);
            }
        }
    }

    private static final class Field {
        private final JsonElement defaultValue;
        private final Class<?> javaType;
        private final Set<JsonPrimitive> enumChoices;

        private Field(Object value) {
            defaultValue = value instanceof JsonElement
                    ? GSON.fromJson(GSON.toJson((JsonElement) value), JsonElement.class) : GSON.toJsonTree(value);
            if (value instanceof Enum<?>) {
                javaType = ((Enum<?>) value).getDeclaringClass();
                Set<JsonPrimitive> names = new LinkedHashSet<>();
                for (Object constant : javaType.getEnumConstants()) {
                    names.add(GSON.toJsonTree(constant, javaType).getAsJsonPrimitive());
                }
                enumChoices = Collections.unmodifiableSet(names);
            } else {
                // Collection implementations from callers need not be constructible by Gson.
                javaType = value == null || value instanceof JsonElement || value instanceof Collection
                        || value instanceof Map ? null : value.getClass();
                enumChoices = Collections.emptySet();
            }
        }

        private boolean isString() {
            return defaultValue.isJsonPrimitive() && defaultValue.getAsJsonPrimitive().isString();
        }

        private Collection<JsonPrimitive> valueChoices() {
            if (defaultValue.isJsonPrimitive() && defaultValue.getAsJsonPrimitive().isBoolean()) {
                return BOOLEAN_CHOICES;
            }
            return enumChoices;
        }

        private void validate(String key, JsonElement value) {
            if (defaultValue.isJsonNull()) {
                return;
            }
            if (!sameJsonType(value)) {
                throw new IllegalArgumentException("Unexpected JSON type for " + key + ".");
            }
            if (javaType != null) {
                try {
                    validateNumber(value);
                    Object parsed = GSON.fromJson(GSON.toJson(value), javaType);
                    if (javaType.isEnum() && parsed == null) {
                        throw new IllegalArgumentException("Unknown enum value.");
                    }
                } catch (RuntimeException invalid) {
                    throw new IllegalArgumentException("Invalid " + javaType.getSimpleName() + " value for " + key + ".", invalid);
                }
            }
        }

        private boolean sameJsonType(JsonElement value) {
            if (!defaultValue.isJsonPrimitive() || !value.isJsonPrimitive()) {
                return defaultValue.getClass() == value.getClass();
            }
            JsonPrimitive expected = defaultValue.getAsJsonPrimitive();
            JsonPrimitive actual = value.getAsJsonPrimitive();
            return expected.isString() == actual.isString() && expected.isBoolean() == actual.isBoolean();
        }

        private void validateNumber(JsonElement value) {
            if (javaType == Byte.class) {
                value.getAsBigDecimal().byteValueExact();
            } else if (javaType == Short.class) {
                value.getAsBigDecimal().shortValueExact();
            } else if (javaType == Integer.class) {
                value.getAsBigDecimal().intValueExact();
            } else if (javaType == Long.class) {
                value.getAsBigDecimal().longValueExact();
            } else if ((javaType == Float.class && !Float.isFinite(value.getAsFloat()))
                    || (javaType == Double.class && !Double.isFinite(value.getAsDouble()))) {
                throw new NumberFormatException("Expected a finite number.");
            }
        }
    }
}
