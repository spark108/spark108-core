package ru.spark108.core.client;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import ru.spark108.core.ConfigEditor;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ConfigBrowserTest {
    @Test
    public void showsOneRowPerFileAndFiltersByNameIdOrFile() {
        Map<String, String> catalog = new LinkedHashMap<>();
        catalog.put("spark108.portal.phrase", "Дракон");
        catalog.put("spark108.portal.config", "Дракон");
        catalog.put("second.portal.config", "Дракон");
        ConfigBrowser browser = new ConfigBrowser(catalog);
        assertEquals(3, browser.files.size());
        assertEquals("Дракон", browser.files.get(0).title);
        assertEquals("config.json", browser.files.get(0).detail);
        assertEquals("config.json  [second]", browser.files.get(1).detail);
        assertEquals("phrase.json", browser.files.get(2).detail);
        browser.filter(" PHRASE.json ");
        assertEquals(1, browser.files.size());
        browser.filter("драк");
        assertEquals(3, browser.files.size());
        browser.filter("PORTAL");
        assertEquals(3, browser.files.size());
    }

    @Test
    public void keepsRejectedDraftAndSwitchesBetweenFieldAndDocument() {
        ConfigEditor.Response file = new ConfigEditor.Response();
        file.address = "spark108.portal.config";
        file.document = "{\"text\":\"Привет\", \"flag\":true, \"extra\":\"§a\"}";
        file.choices = new LinkedHashMap<>();
        file.choices.put("text", Collections.emptyList());
        file.choices.put("flag", Arrays.asList(new JsonPrimitive(true), new JsonPrimitive(false)));
        ConfigBrowser browser = new ConfigBrowser(Collections.singletonMap(file.address, "Portal"));
        browser.open(file.address);
        browser.receive(file);
        assertEquals(2, browser.fields.size());
        browser.edit("flag");
        browser.cycle();
        assertEquals("false", browser.draft);
        browser.save();
        browser.fail("Ошибка");
        assertTrue(browser.dirty());
        assertEquals("false", browser.draft);
        browser.cancel();
        browser.edit("text");
        assertEquals("Привет", browser.draft);
        browser.cancel();
        browser.edit(null);
        assertTrue(browser.raw);
        assertTrue(browser.draft.contains("\"extra\":\"\\u00a7a\""));
        assertFalse(browser.dirty());
    }
}
