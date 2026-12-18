package ru.spark108.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

final class ConfigurationJson {
    static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final Gson PRETTY_GSON = new GsonBuilder().serializeNulls()
            .disableHtmlEscaping().setPrettyPrinting().create();

    private ConfigurationJson() {
    }

    static JsonElement parse(String text) throws IOException {
        // Minecraft's Gson 2.2.4 requires a top-level object or array in strict mode.
        JsonArray values = parse(new StringReader("[" + text + "]")).getAsJsonArray();
        if (values.size() != 1) {
            throw new IOException("Expected one JSON value.");
        }
        return values.get(0);
    }

    private static JsonElement parse(Reader source) throws IOException {
        JsonReader reader = new JsonReader(source);
        JsonElement element = GSON.getAdapter(JsonElement.class).read(reader);
        if (reader.peek() != JsonToken.END_DOCUMENT) {
            throw new IOException("Unexpected data following the JSON value.");
        }
        return element;
    }

    static JsonObject read(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement value = parse(reader);
            if (!value.isJsonObject()) {
                throw new IOException("Expected a JSON object at the top level.");
            }
            return value.getAsJsonObject();
        }
    }

    static void write(Path file, JsonObject values) throws IOException {
        Path directory = Files.createDirectories(file.getParent());
        Path temporaryFile = Files.createTempFile(directory, ".spark108-", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporaryFile, StandardCharsets.UTF_8)) {
                PRETTY_GSON.toJson(values, writer);
                writer.write('\n');
            } catch (JsonParseException failure) {
                throw new IOException("Could not write JSON.", failure);
            }
            try {
                Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporaryFile, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(temporaryFile);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }
}
