package de.jawollo07.whitelistPlugin.Velocity.Commands;

import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;

import de.jawollo07.whitelistPlugin.Velocity.VelocityPlugin;

import com.mojang.brigadier.Command;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import com.mojang.brigadier.tree.LiteralCommandNode;

public final class PluginCommand {
    private PluginCommand() {
    }

    public static BrigadierCommand createBrigadierCommand(final VelocityPlugin plugin) {
        LiteralCommandNode<CommandSource> command = BrigadierCommand.literalArgumentBuilder("whpl")
                .requires(source -> source.hasPermission("whitelist.admin"))
                .executes(context -> sendHelp(context.getSource()))
                .then(BrigadierCommand.literalArgumentBuilder("help")
                        .executes(context -> sendHelp(context.getSource())))
                .then(BrigadierCommand.literalArgumentBuilder("reload")
                        .executes(context -> reconnectDatabase(context.getSource(), plugin, false)))
                .then(BrigadierCommand.literalArgumentBuilder("restart")
                        .executes(context -> reconnectDatabase(context.getSource(), plugin, true)))
                .build();

        return new BrigadierCommand(command);
    }

    private static int sendHelp(CommandSource source) {
        source.sendMessage(Component.text("Whitelist-Plugin Befehle:", NamedTextColor.GOLD));
        source.sendMessage(Component.text("/whpl help", NamedTextColor.YELLOW)
                .append(Component.text(" - zeigt diese Hilfe", NamedTextColor.GRAY)));
        source.sendMessage(Component.text("/whpl reload", NamedTextColor.YELLOW)
                .append(Component.text(" - lädt Konfiguration und Datenbank neu", NamedTextColor.GRAY)));
        source.sendMessage(Component.text("/whpl restart", NamedTextColor.YELLOW)
                .append(Component.text(" - startet die Whitelist-Datenbankverbindung neu", NamedTextColor.GRAY)));
        return Command.SINGLE_SUCCESS;
    }

    private static int reconnectDatabase(CommandSource source, VelocityPlugin plugin, boolean restart) {
        boolean reconnected = restart
                ? plugin.getDatabaseManager().reconnect()
                : plugin.reloadConfiguration();
        if (reconnected) {
            String message = restart
                    ? "Whitelist-Datenbankverbindung wurde neu gestartet."
                    : "Whitelist-Konfiguration und Datenbank wurden neu geladen.";
            source.sendMessage(Component.text(message, NamedTextColor.GREEN));
        } else {
            source.sendMessage(Component.text(
                    "Die Whitelist-Datenbank konnte nicht verbunden werden. Details stehen im Server-Log.",
                    NamedTextColor.RED));
        }
        return Command.SINGLE_SUCCESS;
    }
}
