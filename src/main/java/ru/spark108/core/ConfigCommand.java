package ru.spark108.core;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.ChatComponentText;

import java.io.IOException;
import java.util.Arrays;
import java.util.Set;

final class ConfigCommand extends CommandBase {
    private static final String FIELD_ADDRESS = "<root>.<mod_id>.<file>.<key>";

    @Override
    public String getCommandName() {
        return "cmgr";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/cmgr get " + FIELD_ADDRESS + " | set " + FIELD_ADDRESS + " <value>"
                + " | list [<root>[.<mod_id>[.<file>]]] | reload";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 0) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        try {
            switch (args[0]) {
                case "get":
                case "set":
                    fieldCommand(sender, args);
                    break;
                case "list":
                    list(sender, args);
                    break;
                case "reload":
                    if (args.length != 1) {
                        throw new WrongUsageException("/cmgr reload");
                    }
                    reload(sender);
                    break;
                default:
                    throw new WrongUsageException(getCommandUsage(sender));
            }
        } catch (IllegalArgumentException failure) {
            throw new CommandException("%s", failure.getMessage());
        }
    }

    private void fieldCommand(ICommandSender sender, String[] args) {
        boolean set = args[0].equals("set");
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
        if (set) {
            String value = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            try {
                section.set(key, value);
            } catch (IOException failure) {
                throw new CommandException("%s", "Could not save " + address + ". " + failure.getMessage());
            }
        }
        message(sender, address + " = " + section.get(key));
    }

    private void list(ICommandSender sender, String[] args) {
        if (args.length > 2) {
            throw new WrongUsageException("/cmgr list [<root>[.<mod_id>[.<file>]]]");
        }
        String[] address = args.length == 1 ? new String[0] : args[1].split("\\.", -1);
        if (address.length > 3) {
            throw new WrongUsageException("/cmgr list [<root>[.<mod_id>[.<file>]]]");
        }
        Set<String> entries;
        if (address.length == 3) {
            entries = section(address).getKeys();
        } else {
            entries = ConfigManager.list(address);
            if (address.length > 0 && entries.isEmpty()) {
                throw new CommandException("%s", "Unknown configuration path: " + args[1]);
            }
        }
        String[] labels = {"Roots", "Mods", "Files", "Keys"};
        message(sender, labels[address.length] + ": " + (entries.isEmpty() ? "(none)" : String.join(", ", entries)));
    }

    private ConfigurationSection section(String[] address) {
        ConfigurationSection section = ConfigManager.get(address[1], address[2], address[0]);
        if (section == null) {
            throw new CommandException("%s",
                    "Unknown configuration: " + address[0] + "." + address[1] + "." + address[2]);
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
                message(sender, "Could not reload " + section.address() + ". " + failure.getMessage());
            }
        }
        message(sender, "Reloaded " + reloaded + " configuration(s). Failed: " + failed + ".");
    }

    private void message(ICommandSender sender, String text) {
        sender.addChatMessage(new ChatComponentText(text));
    }
}
