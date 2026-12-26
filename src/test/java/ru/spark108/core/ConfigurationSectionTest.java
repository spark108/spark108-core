package ru.spark108.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigurationSectionTest {
    @Test
    void persistsValuesAndRetainsLastValidState(@TempDir Path temp) throws IOException {
        var section = new ConfigurationSection("example").add("text", "Привет").add("limits.n", 12);
        var notifications = new AtomicInteger();
        section.addChangeListener(ignored -> notifications.incrementAndGet());
        Path file = temp.resolve("example/config.json");
        section.register(file);
        assertTrue(Files.isRegularFile(file));
        assertEquals(0, notifications.get());
        section.set("text", "Добро пожаловать §a");
        section.set("limits.n", "42");
        section.reload();
        assertEquals("Добро пожаловать §a", section.get("text", String.class));
        assertThrows(IllegalArgumentException.class, () -> section.set("limits.n", "3.5"));
        assertThrows(IllegalArgumentException.class, () -> section.set("limits.n", "0, 1"));
        Files.writeString(file, "{");
        assertThrows(IOException.class, section::reload);
        assertEquals(42, section.get("limits.n", Integer.class));
        assertEquals(3, notifications.get());
        section.reset("limits.n");
        assertEquals(12, section.get("limits.n", Integer.class));
        assertEquals(4, notifications.get());
    }

    @Test
    void preservesUnknownFieldsAndRejectsUnsafePaths(@TempDir Path temp) throws IOException {
        assertThrows(IllegalArgumentException.class, () -> new ConfigurationSection("../example"));
        var section = new ConfigurationSection("example").add("preview", true);
        Path file = Files.writeString(temp.resolve("example.json"), "{\"keep\":123}");
        section.register(file);
        assertTrue(section.get("preview", Boolean.class));
        section.set("preview", "false");
        assertEquals(123, ConfigurationJson.read(file).get("keep").getAsInt());
        assertFalse(section.get("preview", Boolean.class));
    }
}
