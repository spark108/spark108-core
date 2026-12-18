package ru.spark108.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

public final class ConfigManager {
    private static final Map<Path, ConfigurationSection> SECTIONS = new LinkedHashMap<>();
    private static Path configDirectory;

    private ConfigManager() {
    }

    static synchronized void initialize(Path directory) {
        configDirectory = directory.toAbsolutePath().normalize();
    }

    /** Loads the section from disk and creates its default file if needed. */
    public static synchronized void register(ConfigurationSection section) {
        Objects.requireNonNull(section, "section");
        if (configDirectory == null) {
            throw new IllegalStateException("Register configurations during or after Forge preInit, after Spark108-Core.");
        }
        Path file = resolve(section.getModId(), section.getFileName(), section.getRoot());
        if (SECTIONS.containsKey(file)) {
            throw new IllegalStateException("Configuration already registered: " + section.address());
        }
        try {
            section.register(file);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not register " + section.address() + " at " + file, failure);
        }
        SECTIONS.put(file, section);
    }

    public static ConfigurationSection get(String modId) {
        return get(modId, ConfigurationSection.DEFAULT_FILE_NAME);
    }

    public static ConfigurationSection get(String modId, String fileName) {
        return get(modId, fileName, ConfigurationSection.DEFAULT_ROOT);
    }

    /** Returns the live registered section, or null if the address is unknown. */
    public static synchronized ConfigurationSection get(String modId, String fileName, String root) {
        ConfigurationSection.validatePathPart("mod id", modId);
        ConfigurationSection.validatePathPart("file name", fileName);
        ConfigurationSection.validatePathPart("root", root);
        return configDirectory == null ? null : SECTIONS.get(resolve(modId, fileName, root));
    }

    static synchronized Collection<ConfigurationSection> registeredSections() {
        return new ArrayList<>(SECTIONS.values());
    }

    static synchronized Set<String> list(String[] address) {
        Path parent = configDirectory;
        for (String part : address) {
            parent = parent.resolve(ConfigurationSection.validatePathPart("address component", part));
        }
        Set<String> names = new TreeSet<>();
        for (Map.Entry<Path, ConfigurationSection> entry : SECTIONS.entrySet()) {
            if (entry.getKey().startsWith(parent)) {
                names.add(address.length == 2 ? entry.getValue().getFileName()
                        : entry.getKey().getName(parent.getNameCount()).toString());
            }
        }
        return names;
    }

    private static Path resolve(String modId, String fileName, String root) {
        return configDirectory.resolve(root).resolve(modId).resolve(fileName + ".json");
    }
}
