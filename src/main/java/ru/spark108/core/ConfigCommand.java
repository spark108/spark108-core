package ru.spark108.core;

import com.google.gson.JsonPrimitive;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import static net.minecraft.util.EnumChatFormatting.AQUA;
import static net.minecraft.util.EnumChatFormatting.DARK_AQUA;
import static net.minecraft.util.EnumChatFormatting.GRAY;
import static net.minecraft.util.EnumChatFormatting.GREEN;
import static net.minecraft.util.EnumChatFormatting.RED;
import static net.minecraft.util.EnumChatFormatting.WHITE;
import static net.minecraft.util.EnumChatFormatting.YELLOW;

final class ConfigCommand extends CommandBase {
    static final int LEVEL = 2;
    private static final String GUI_USAGE = "/cmgr gui";
    private static final String FIELD_ADDRESS = "<root>.<mod_id>.<file>.<key>";
    private static final String GET_USAGE = "/cmgr get " + FIELD_ADDRESS;
    private static final String SET_USAGE = "/cmgr set " + FIELD_ADDRESS + " <value>";
    private static final String RESET_USAGE = "/cmgr reset " + FIELD_ADDRESS;
    private static final String LIST_USAGE = "/cmgr list [<root>[.<mod_id>[.<file>]]]";
    private static final String RELOAD_USAGE = "/cmgr reload";
    private static final List<String> SUBCOMMANDS = Arrays.asList("gui", "get", "set", "reset", "list", "reload");
    private static final List<String> USAGES = Arrays.asList(GUI_USAGE, GET_USAGE, SET_USAGE, RESET_USAGE, LIST_USAGE, RELOAD_USAGE);
    private static final String[] LIST_LABELS = {"Roots", "Mods", "Files", "Keys"};

    private final Map<ICommandSender, String> pendingResets = new WeakHashMap<>();

    @Override
    public String getCommandName() {
        return "cmgr";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return String.join(" | ", USAGES);
    }

    @Override
    public int getRequiredPermissionLevel() {
        return LEVEL;
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (!canCommandSenderUseCommand(sender)) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return matchingCompletions(args[0], "", SUBCOMMANDS);
        }
        if (args.length == 3 && args[0].equals("set")) {
            return completeValue(args[1], args[2]);
        }
        if (args.length != 2) {
            return Collections.emptyList();
        }
        switch (args[0]) {
            case "get":
            case "set":
            case "reset":
                return completeAddress(args[1], true);
            case "list":
                return completeAddress(args[1], false);
            default:
                return Collections.emptyList();
        }
    }

    private List<String> completeAddress(String input, boolean includeKeys) {
        String[] parts = input.split("\\.", 4);
        int level = parts.length - 1;
        try {
            Set<String> candidates;
            if (level == 3) {
                if (!includeKeys) {
                    return Collections.emptyList();
                }
                ConfigurationSection config = ConfigManager.get(parts[1], parts[2], parts[0]);
                candidates = config == null ? Collections.emptySet() : config.getKeys();
            } else {
                candidates = ConfigManager.list(Arrays.copyOf(parts, level));
            }
            String partial = parts[level];
            // The chat replaces the entire address argument, so keep its completed levels.
            String prefix = input.substring(0, input.length() - partial.length());
            return matchingCompletions(partial, prefix, candidates);
        } catch (IllegalArgumentException invalidAddress) {
            return Collections.emptyList();
        }
    }

    private List<String> matchingCompletions(String partial, String prefix, Iterable<String> candidates) {
        List<String> matches = new ArrayList<>();
        for (String candidate : candidates) {
            if (doesStringStartWith(partial, candidate)) {
                matches.add(prefix + candidate);
            }
        }
        return matches;
    }

    private List<String> completeValue(String address, String partial) {
        String[] parts = address.split("\\.", 4);
        if (parts.length != 4 || parts[3].isEmpty()) {
            return Collections.emptyList();
        }
        try {
            ConfigurationSection config = ConfigManager.get(parts[1], parts[2], parts[0]);
            if (config == null) {
                return Collections.emptyList();
            }
            List<String> matches = new ArrayList<>();
            for (JsonPrimitive choice : config.valueChoices(parts[3])) {
                String name = choice.getAsString();
                String token = choice.isString() ? enumToken(name, partial.startsWith("\"")) : name;
                if (doesStringStartWith(partial, name) || doesStringStartWith(partial, token)) {
                    matches.add(token);
                }
            }
            return matches;
        } catch (IllegalArgumentException invalidAddress) {
            return Collections.emptyList();
        }
    }

    private String enumToken(String name, boolean quoted) {
        if (!quoted && !name.isEmpty() && !name.startsWith("\"") && name.indexOf('\u00a7') < 0
                && name.codePoints().noneMatch(character -> Character.isWhitespace(character) || Character.isISOControl(character))) {
            return name;
        }
        // Keep the entire value in one chat word and escape Minecraft's formatting marker.
        return ConfigurationJson.GSON.toJson(name).replace(" ", "\\u0020")
                .replace("\u00a7", "\\u00a7").replace("\u007f", "\\u007f");
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 0) {
            send(sender, colored("Commands", AQUA));
            for (String usage : USAGES) {
                sender.addChatMessage(colored("  " + usage, WHITE));
            }
            return;
        }
        try {
            switch (args[0]) {
                case "gui":
                    if (args.length != 1) {
                        throw new WrongUsageException(GUI_USAGE);
                    }
                    if (!(sender instanceof EntityPlayerMP)) {
                        throw commandError("Редактор может открыть только игрок.");
                    }
                    if (!ConfigPacket.open((EntityPlayerMP) sender)) {
                        throw commandError("Для редактора нужен Spark108-Core с поддержкой GUI на клиенте.");
                    }
                    break;
                case "get":
                case "set":
                case "reset":
                    fieldCommand(sender, args);
                    break;
                case "list":
                    list(sender, args);
                    break;
                case "reload":
                    if (args.length != 1) {
                        throw new WrongUsageException(RELOAD_USAGE);
                    }
                    reload(sender);
                    break;
                default:
                    throw new WrongUsageException(getCommandUsage(sender));
            }
        } catch (IllegalArgumentException failure) {
            throw commandError(failure.getMessage());
        }
    }

    private void fieldCommand(ICommandSender sender, String[] args) {
        boolean set = args[0].equals("set");
        boolean reset = args[0].equals("reset");
        String usage = "/cmgr " + args[0] + " " + FIELD_ADDRESS + (set ? " <value>" : "");
        if (set ? args.length < 3 : args.length != 2) {
            throw new WrongUsageException(usage);
        }
        String address = args[1];
        String[] parts = address.split("\\.", 4);
        if (parts.length != 4 || parts[3].isEmpty()) {
            throw new WrongUsageException(usage);
        }
        ConfigurationSection section = section(parts);
        String key = parts[3];
        try {
            if (set) {
                section.set(key, String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            } else if (reset) {
                if (!confirmReset(sender, section, key)) {
                    return;
                }
                section.reset(key);
            }
        } catch (IOException failure) {
            throw commandError("Could not save " + address + ". " + failure.getMessage());
        }
        IChatComponent name = colored(address, AQUA);
        IChatComponent value = colored(" = ", GRAY).appendSibling(colored(section.get(key).toString(), WHITE));
        if (set || reset) {
            send(sender, colored(set ? "Saved " : "Reset ", GREEN), name, value);
        } else {
            send(sender, name, value);
        }
    }

    private boolean confirmReset(ICommandSender sender, ConfigurationSection section, String key) {
        String defaultValue = section.defaultValue(key);
        String address = section.address() + "." + key;
        synchronized (pendingResets) {
            if (address.equals(pendingResets.put(sender, address))) {
                pendingResets.remove(sender);
                return true;
            }
        }
        send(sender, colored("Reset ", YELLOW), colored(address, AQUA), colored(" to ", GRAY),
                colored(defaultValue, WHITE), colored("? Repeat /cmgr reset " + address + " to confirm.", YELLOW));
        return false;
    }

    private void list(ICommandSender sender, String[] args) {
        if (args.length > 2) {
            throw new WrongUsageException(LIST_USAGE);
        }
        String[] address = args.length == 1 ? new String[0] : args[1].split("\\.", -1);
        if (address.length > 3) {
            throw new WrongUsageException(LIST_USAGE);
        }
        Set<String> entries;
        if (address.length == 3) {
            entries = section(address).getKeys();
        } else {
            entries = ConfigManager.list(address);
            if (address.length > 0 && entries.isEmpty()) {
                throw commandError("Unknown configuration path: " + args[1]);
            }
        }
        String scope = address.length == 0 ? "" : " in " + args[1];
        send(sender, colored(LIST_LABELS[address.length], AQUA),
                colored(" (" + entries.size() + ")" + scope, GRAY));
        for (String entry : entries) {
            sender.addChatMessage(colored("  - ", GRAY).appendSibling(colored(entry, WHITE)));
        }
    }

    private ConfigurationSection section(String[] address) {
        ConfigurationSection section = ConfigManager.get(address[1], address[2], address[0]);
        if (section == null) {
            throw commandError("Unknown configuration: " + address[0] + "." + address[1] + "." + address[2]);
        }
        return section;
    }

    private void reload(ICommandSender sender) {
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
    }

    private void send(ICommandSender sender, IChatComponent... parts) {
        IChatComponent line = colored("[cmgr] ", DARK_AQUA);
        for (IChatComponent part : parts) {
            line.appendSibling(part);
        }
        sender.addChatMessage(line);
    }

    private IChatComponent colored(String text, EnumChatFormatting color) {
        return new ChatComponentText(literalText(text)).setChatStyle(new ChatStyle().setColor(color));
    }

    private CommandException commandError(String message) {
        return new CommandException("%s", literalText(message));
    }

    private String literalText(String text) {
        // The Minecraft chat renderer interprets a raw section sign even in a text component.
        return String.valueOf(text).replace("\u00a7", "\\u00a7");
    }
}
