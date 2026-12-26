package ru.spark108.core;

import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static net.minecraft.ChatFormatting.AQUA;
import static net.minecraft.ChatFormatting.DARK_AQUA;
import static net.minecraft.ChatFormatting.GRAY;
import static net.minecraft.ChatFormatting.GREEN;
import static net.minecraft.ChatFormatting.RED;
import static net.minecraft.ChatFormatting.WHITE;
import static net.minecraft.ChatFormatting.YELLOW;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class ConfigCommand {
    private static final String FIELD_ADDRESS = "<root>.<mod_id>.<file>.<key>";
    private static final String GET_USAGE = "/cmgr get " + FIELD_ADDRESS;
    private static final String SET_USAGE = "/cmgr set " + FIELD_ADDRESS + " <value>";
    private static final String RESET_USAGE = "/cmgr reset " + FIELD_ADDRESS;
    private static final String LIST_USAGE = "/cmgr list [<root>[.<mod_id>[.<file>]]]";
    private static final String RELOAD_USAGE = "/cmgr reload";
    private static final List<String> USAGES = List.of("/cmgr gui", GET_USAGE, SET_USAGE, RESET_USAGE, LIST_USAGE, RELOAD_USAGE);
    private static final String[] LIST_LABELS = {"Roots", "Mods", "Files", "Keys"};

    // A dispatcher belongs to one server session. Its source stacks are recreated for every command.
    private final Map<CommandSource, String> pendingResets = new WeakHashMap<>();

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        ConfigCommand command = new ConfigCommand();
        dispatcher.register(literal("cmgr")
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .executes(context -> help(context.getSource()))
                .then(literal("gui").executes(context -> {
                    if (!ConfigPacket.open(context.getSource().getPlayerOrException())) {
                        throw commandError("Для редактора нужен Spark108-Core с поддержкой GUI на клиенте.");
                    }
                    return 1;
                }))
                .then(command.field("get", GET_USAGE))
                .then(command.field("set", SET_USAGE))
                .then(command.field("reset", RESET_USAGE))
                .then(literal("list")
                        .executes(context -> list(context.getSource(), ""))
                        .then(argument("path", word())
                                .suggests((context, builder) -> suggest(builder, false, false))
                                .executes(context -> list(context.getSource(), getString(context, "path")))))
                .then(literal("reload").executes(context -> reload(context.getSource()))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> field(String action, String usage) {
        boolean set = action.equals("set");
        // word() excludes valid keys such as "цвет" and "ui:scale". Split only at the first space
        // so quoted JSON, backslashes and spaces in the value reach the section unchanged.
        String argumentName = set ? "address value" : "address";
        return literal(action)
                .executes(context -> { throw commandError(usage); })
                .then(argument(argumentName, greedyString())
                        .suggests((context, builder) -> suggest(builder, true, set))
                        .executes(context -> fieldCommand(context.getSource(), action, usage,
                                getString(context, argumentName))));
    }

    private static CompletableFuture<Suggestions> suggest(SuggestionsBuilder builder, boolean includeKeys, boolean set) {
        String input = builder.getRemaining();
        int separator = input.indexOf(' ');
        try {
            if (separator < 0) {
                completeAddress(builder, input, includeKeys);
            } else if (set) {
                builder = builder.createOffset(builder.getStart() + separator + 1);
                completeValue(builder, input.substring(0, separator));
            }
        } catch (IllegalArgumentException invalidAddress) {
            // An incomplete path is normal while typing.
        }
        return builder.buildFuture();
    }

    private static void completeAddress(SuggestionsBuilder builder, String input, boolean includeKeys) {
        String[] parts = input.split("\\.", 4);
        int level = parts.length - 1;
        Set<String> candidates;
        if (level == 3) {
            if (!includeKeys) {
                return;
            }
            ConfigurationSection config = ConfigManager.get(parts[1], parts[2], parts[0]);
            if (config == null) {
                return;
            }
            candidates = config.getKeys();
        } else {
            candidates = ConfigManager.list(Arrays.copyOf(parts, level));
        }
        String partial = parts[level];
        String prefix = input.substring(0, input.length() - partial.length());
        for (String candidate : candidates) {
            if (startsWith(candidate, partial)) {
                builder.suggest(prefix + candidate);
            }
        }
    }

    private static void completeValue(SuggestionsBuilder builder, String address) {
        String[] parts = address.split("\\.", 4);
        if (parts.length != 4 || parts[3].isEmpty()) {
            return;
        }
        ConfigurationSection config = ConfigManager.get(parts[1], parts[2], parts[0]);
        if (config == null) {
            return;
        }
        String partial = builder.getRemaining();
        for (JsonPrimitive choice : config.valueChoices(parts[3])) {
            String name = choice.getAsString();
            String token = choice.isString() ? enumToken(name, partial.startsWith("\"")) : name;
            if (startsWith(name, partial) || startsWith(token, partial)) {
                builder.suggest(token);
            }
        }
    }

    private static boolean startsWith(String name, String partial) {
        return name.regionMatches(true, 0, partial, 0, partial.length());
    }

    private static String enumToken(String name, boolean quoted) {
        if (!quoted && !name.isEmpty() && !name.startsWith("\"") && name.indexOf('\u00a7') < 0
                && name.codePoints().noneMatch(character -> Character.isWhitespace(character) || Character.isISOControl(character))) {
            return name;
        }
        // Keep the entire value in one chat word and escape Minecraft's formatting marker.
        return ConfigurationJson.GSON.toJson(name).replace(" ", "\\u0020")
                .replace("\u00a7", "\\u00a7").replace("\u007f", "\\u007f");
    }

    private static int help(CommandSourceStack sender) {
        send(sender, colored("Commands", AQUA));
        for (String usage : USAGES) {
            sender.sendSuccess(() -> colored("  " + usage, WHITE), false);
        }
        return 1;
    }

    private int fieldCommand(CommandSourceStack sender, String action, String usage, String input) throws CommandSyntaxException {
        boolean set = action.equals("set");
        boolean reset = action.equals("reset");
        int separator = input.indexOf(' ');
        if (set ? separator < 0 || separator == input.length() - 1 : separator >= 0) {
            throw commandError(usage);
        }
        String address = set ? input.substring(0, separator) : input;
        String[] parts = address.split("\\.", 4);
        if (parts.length != 4 || parts[3].isEmpty()) {
            throw commandError(usage);
        }
        try {
            ConfigurationSection section = section(parts);
            String key = parts[3];
            if (set) {
                section.set(key, input.substring(separator + 1));
            } else if (reset) {
                if (!confirmReset(sender, section, key)) {
                    return 0;
                }
                section.reset(key);
            }
            Component name = colored(address, AQUA);
            Component value = colored(" = ", GRAY).append(colored(section.get(key).toString(), WHITE));
            if (set || reset) {
                send(sender, colored(set ? "Saved " : "Reset ", GREEN), name, value);
            } else {
                send(sender, name, value);
            }
            return 1;
        } catch (IllegalArgumentException failure) {
            throw commandError(failure.getMessage());
        } catch (IOException failure) {
            throw commandError("Could not save " + address + ". " + failure.getMessage());
        }
    }

    private boolean confirmReset(CommandSourceStack sender, ConfigurationSection section, String key) {
        String defaultValue = section.defaultValue(key);
        String address = section.address() + "." + key;
        if (address.equals(pendingResets.put(sender.source, address))) {
            pendingResets.remove(sender.source);
            return true;
        }
        send(sender, colored("Reset ", YELLOW), colored(address, AQUA), colored(" to ", GRAY),
                colored(defaultValue, WHITE), colored("? Repeat /cmgr reset " + address + " to confirm.", YELLOW));
        return false;
    }

    private static int list(CommandSourceStack sender, String path) throws CommandSyntaxException {
        String[] address = path.isEmpty() ? new String[0] : path.split("\\.", -1);
        if (address.length > 3) {
            throw commandError(LIST_USAGE);
        }
        Set<String> entries;
        try {
            entries = address.length == 3 ? section(address).getKeys() : ConfigManager.list(address);
        } catch (IllegalArgumentException failure) {
            throw commandError(failure.getMessage());
        }
        if (address.length > 0 && address.length < 3 && entries.isEmpty()) {
            throw commandError("Unknown configuration path: " + path);
        }
        String scope = path.isEmpty() ? "" : " in " + path;
        send(sender, colored(LIST_LABELS[address.length], AQUA),
                colored(" (" + entries.size() + ")" + scope, GRAY));
        for (String entry : entries) {
            sender.sendSuccess(() -> colored("  - ", GRAY).append(colored(entry, WHITE)), false);
        }
        return entries.size();
    }

    private static ConfigurationSection section(String[] address) throws CommandSyntaxException {
        ConfigurationSection section = ConfigManager.get(address[1], address[2], address[0]);
        if (section == null) {
            throw commandError("Unknown configuration: " + address[0] + "." + address[1] + "." + address[2]);
        }
        return section;
    }

    private static int reload(CommandSourceStack sender) {
        int reloaded = 0;
        int failed = 0;
        for (ConfigurationSection section : ConfigManager.registeredSections()) {
            try {
                section.reload();
                reloaded++;
            } catch (IOException failure) {
                failed++;
                send(sender, colored("Could not reload ", RED), colored(section.address(), AQUA),
                        colored(". " + failure.getMessage(), GRAY));
            }
        }
        send(sender, colored("Reloaded " + reloaded, GREEN), colored(" | ", GRAY),
                colored("Failed " + failed, failed == 0 ? GRAY : RED));
        return reloaded;
    }

    private static void send(CommandSourceStack sender, Component... parts) {
        MutableComponent line = colored("[cmgr] ", DARK_AQUA);
        for (Component part : parts) {
            line.append(part);
        }
        sender.sendSuccess(() -> line, false);
    }

    private static MutableComponent colored(String text, ChatFormatting color) {
        return Component.literal(literalText(text)).withStyle(color);
    }

    private static CommandSyntaxException commandError(String message) {
        return new SimpleCommandExceptionType(Component.literal(literalText(message))).create();
    }

    private static String literalText(String text) {
        // The Minecraft chat renderer interprets a raw section sign even in a text component.
        return String.valueOf(text).replace("\u00a7", "\\u00a7");
    }
}
