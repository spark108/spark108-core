package ru.spark108.core;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class ConfigEditorTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private enum Mode { AUTO, MANUAL }

    @Test
    public void listsEveryRegisteredFileButOnlySendsValuesToOperators() throws IOException {
        ConfigManager.initialize(temp.getRoot().toPath());
        ConfigurationSection section = new ConfigurationSection("example")
                .add("preview", true).add("title", "Заголовок").add("mode", Mode.AUTO);
        ConfigManager.register(section);
        ConfigManager.register(new ConfigurationSection("example", "phrase"));
        ConfigManager.register(new ConfigurationSection("example", "phrase", "another"));

        ConfigEditor.Response catalog = ConfigEditor.decode(ConfigEditor.catalog(id -> "Example"));
        assertEquals("Example", catalog.files.get("spark108.example.config"));
        assertEquals("Example", catalog.files.get("spark108.example.phrase"));
        assertEquals("Example", catalog.files.get("another.example.phrase"));
        assertNull(catalog.document);

        String read = ConfigEditor.request(section.address(), -1, null, null);
        ConfigEditor.Response denied = ConfigEditor.decode(ConfigEditor.handle(false, read));
        assertNull(denied.document);
        assertNotNull(denied.error);
        assertNotNull(ConfigEditor.decode(ConfigEditor.handle(true, "{}")).error);
        assertNotNull(send("../secret.example.phrase", 0, null, null).error);
        assertNotNull(send("spark108.example.unknown", 0, null, null).error);

        ConfigEditor.Response opened = ConfigEditor.decode(ConfigEditor.handle(true, read));
        assertEquals(2, opened.choices.get("preview").size());
        assertEquals(2, opened.choices.get("mode").size());
        assertTrue(opened.choices.get("title").isEmpty());
        assertEquals("Заголовок", opened.values().get("title").getAsString());

        String write = ConfigEditor.request(section.address(), opened.revision, "preview", "false");
        assertNotNull(ConfigEditor.decode(ConfigEditor.handle(false, write)).error);
        assertTrue(section.get("preview", Boolean.class));
        assertNotNull(send(section.address(), opened.revision, "preview", "false,true").error);
        assertNotNull(send(section.address(), opened.revision, "mode", "\"missing\"").error);
        assertNotNull(send(section.address(), opened.revision, "unknown", "5").error);
        String duplicate = opened.document.replaceFirst("\\{", "{\"preview\":false,");
        assertNotNull(send(section.address(), opened.revision, null, duplicate).error);
        String nested = "0";
        for (int i = 0; i < 80; i++) {
            nested = "[" + nested + "]";
        }
        assertTrue(send(section.address(), opened.revision, "title", nested).error.contains("вложенности"));
        ConfigEditor.Response saved = ConfigEditor.decode(ConfigEditor.handle(true, write));
        assertNull(saved.error);
        assertFalse(saved.values().get("preview").getAsBoolean());
        assertNotNull(ConfigEditor.decode(ConfigEditor.handle(true, write)).error);
        section.set("title", "Новое значение");
        assertNotNull(send(section.address(), saved.revision, "title", "\"Old\"").error);
        assertEquals("Новое значение", section.get("title", String.class));
        ConfigEditor.Response current = ConfigEditor.decode(ConfigEditor.handle(true, read));
        ConfigEditor.Response document = send(section.address(), current.revision, null,
                current.document.replace("Новое значение", "Привет §a").replace("AUTO", "MANUAL"));
        assertNull(document.error);
        assertEquals(Mode.MANUAL, section.get("mode", Mode.class));
        assertEquals("Привет §a", section.get("title", String.class));
    }

    private ConfigEditor.Response send(String address, long revision, String key, String json) {
        return ConfigEditor.decode(ConfigEditor.handle(true, ConfigEditor.request(address, revision, key, json)));
    }

    @Test
    public void documentIsValidatedBeforeOneWriteAndOneNotification() throws IOException {
        Path path = temp.getRoot().toPath().resolve("test.json");
        Files.write(path, "{\"extra\":[1],\"n\":3}".getBytes(StandardCharsets.UTF_8));
        ConfigurationSection section = new ConfigurationSection("sample").add("flag", true).add("n", 1);
        section.register(path);
        AtomicInteger notifications = new AtomicInteger();
        section.addChangeListener(ignored -> notifications.incrementAndGet());
        long revision = section.revision();
        assertTrue(section.document().contains("\"extra\""));
        byte[] before = Files.readAllBytes(path);
        for (String invalid : new String[] {
                "[]", "{\"flag\":false,\"n\":2}", "{\"flag\":false,\"extra\":[1]}",
                "{\"flag\":false,\"n\":2.5,\"extra\":[1]}", "{\"flag\":false,\"n\":2,\"extra\":[2]}",
                "{\"flag\":false,\"n\":2,\"extra\":[1],\"new\":1}"}) {
            assertThrows(IllegalArgumentException.class, () -> section.edit(revision, null, ConfigurationJson.parse(invalid)));
        }
        assertEquals(0, notifications.get());
        assertArrayEquals(before, Files.readAllBytes(path));
        assertTrue(section.get("flag", Boolean.class));
        section.edit(revision, null, ConfigurationJson.parse("{\"flag\":false,\"n\":8,\"extra\":[1]}"));
        assertEquals(1, notifications.get());
        assertEquals(8, ConfigurationJson.read(path).get("n").getAsInt());
        assertFalse(section.get("flag", Boolean.class));
        long saved = section.revision();
        section.reload();
        assertThrows(IllegalArgumentException.class, () -> section.edit(saved, "flag", ConfigurationJson.parse("true")));
    }
}
