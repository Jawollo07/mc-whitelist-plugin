package de.jawollo07.whitelistPlugin.Velocity.Commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.permission.Tristate;
import com.velocitypowered.api.proxy.Player;
import de.jawollo07.whitelistPlugin.DatabaseManager;
import de.jawollo07.whitelistPlugin.FloodgateSupport;
import de.jawollo07.whitelistPlugin.MinecraftProfileLookup;
import de.jawollo07.whitelistPlugin.PlayerIdentity;
import de.jawollo07.whitelistPlugin.Velocity.VelocityPlugin;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;

public final class WhitelistCommand {
    private static final int LIST_PAGE_SIZE = 10;
    private static final Pattern PLAYER_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private WhitelistCommand() {
    }

    public static BrigadierCommand createBrigadierCommand(VelocityPlugin plugin) {
        LiteralCommandNode<CommandSource> command = BrigadierCommand.literalArgumentBuilder("whitelist")
                .requires(source -> source.hasPermission("whitelist.admin"))
                .executes(context -> sendHelp(context.getSource()))
                .then(BrigadierCommand.literalArgumentBuilder("help")
                        .executes(context -> sendHelp(context.getSource())))
                .then(BrigadierCommand.literalArgumentBuilder("add")
                        .then(BrigadierCommand.requiredArgumentBuilder("player", StringArgumentType.string())
                                .executes(context -> addPlayer(
                                        context.getSource(),
                                        plugin,
                                        StringArgumentType.getString(context, "player"),
                                        "Manuell hinzugefügt"))
                                .then(BrigadierCommand.requiredArgumentBuilder(
                                                "reason", StringArgumentType.greedyString())
                                        .executes(context -> addPlayer(
                                                context.getSource(),
                                                plugin,
                                                StringArgumentType.getString(context, "player"),
                                                StringArgumentType.getString(context, "reason"))))))
                .then(BrigadierCommand.literalArgumentBuilder("remove")
                        .then(BrigadierCommand.requiredArgumentBuilder("player", StringArgumentType.string())
                                .executes(context -> removePlayer(
                                        context.getSource(),
                                        plugin,
                                        StringArgumentType.getString(context, "player")))))
                .then(BrigadierCommand.literalArgumentBuilder("list")
                        .executes(context -> listPlayers(context.getSource(), plugin, 1))
                        .then(BrigadierCommand.requiredArgumentBuilder(
                                        "page", IntegerArgumentType.integer(1))
                                .executes(context -> listPlayers(
                                        context.getSource(),
                                        plugin,
                                        IntegerArgumentType.getInteger(context, "page")))))
                .then(BrigadierCommand.literalArgumentBuilder("enable")
                        .executes(context -> setWhitelistEnabled(
                                context.getSource(), plugin.getDatabaseManager(), true)))
                .then(BrigadierCommand.literalArgumentBuilder("disable")
                        .executes(context -> setWhitelistEnabled(
                                context.getSource(), plugin.getDatabaseManager(), false)))
                .then(BrigadierCommand.literalArgumentBuilder("status")
                        .executes(context -> showStatus(context.getSource(), plugin.getDatabaseManager())))
                .then(BrigadierCommand.literalArgumentBuilder("reload")
                        .executes(context -> reconnectDatabase(context.getSource(), plugin, false)))
                .then(BrigadierCommand.literalArgumentBuilder("restart")
                        .executes(context -> reconnectDatabase(context.getSource(), plugin, true)))
                .build();

        return new BrigadierCommand(command);
    }

    public static CompletionStage<List<String>> executeRemote(
            VelocityPlugin plugin, Player carrier, List<String> arguments) {
        CapturingCommandSource source = new CapturingCommandSource(carrier);
        CompletionStage<Void> execution;
        if (!carrier.hasPermission("whitelist.admin")) {
            source.sendMessage(Component.text(
                    "Du hast auf dem Velocity-Proxy keine Berechtigung für diesen Befehl.",
                    NamedTextColor.RED));
            execution = CompletableFuture.completedFuture(null);
        } else if (arguments.isEmpty() || arguments.get(0).equalsIgnoreCase("help")) {
            sendHelp(source);
            execution = CompletableFuture.completedFuture(null);
        } else {
            String subcommand = arguments.get(0).toLowerCase(Locale.ROOT);
            switch (subcommand) {
                case "add" -> {
                    if (arguments.size() < 2) {
                        source.sendMessage(Component.text(
                                "Verwendung: /whitelist add <Spielername|Gamertag|UUID> [Grund]",
                                NamedTextColor.RED));
                        execution = CompletableFuture.completedFuture(null);
                    } else {
                        String reason = arguments.size() > 2
                                ? String.join(" ", arguments.subList(2, arguments.size()))
                                : "Manuell hinzugefügt";
                        execution = addPlayerAsync(source, plugin, arguments.get(1), reason)
                                .thenApply(result -> null);
                    }
                }
                case "remove" -> {
                    if (arguments.size() < 2) {
                        source.sendMessage(Component.text(
                                "Verwendung: /whitelist remove <Spielername|Gamertag|UUID>",
                                NamedTextColor.RED));
                        execution = CompletableFuture.completedFuture(null);
                    } else {
                        execution = removePlayerAsync(
                                        source, plugin, String.join(" ", arguments.subList(1, arguments.size())))
                                .thenApply(result -> null);
                    }
                }
                case "list" -> {
                    int page = 1;
                    if (arguments.size() > 1) {
                        try {
                            page = Integer.parseInt(arguments.get(1));
                        } catch (NumberFormatException e) {
                            source.sendMessage(Component.text(
                                    "Die Seite muss eine positive Zahl sein.",
                                    NamedTextColor.RED));
                            execution = CompletableFuture.completedFuture(null);
                            break;
                        }
                    }
                    if (page < 1) {
                        source.sendMessage(Component.text(
                                "Die Seite muss eine positive Zahl sein.",
                                NamedTextColor.RED));
                        execution = CompletableFuture.completedFuture(null);
                        break;
                    }
                    listPlayers(source, plugin, page);
                    execution = CompletableFuture.completedFuture(null);
                }
                case "enable" -> {
                    setWhitelistEnabled(source, plugin.getDatabaseManager(), true);
                    execution = CompletableFuture.completedFuture(null);
                }
                case "disable" -> {
                    setWhitelistEnabled(source, plugin.getDatabaseManager(), false);
                    execution = CompletableFuture.completedFuture(null);
                }
                case "status" -> {
                    showStatus(source, plugin.getDatabaseManager());
                    execution = CompletableFuture.completedFuture(null);
                }
                case "reload" -> {
                    reconnectDatabase(source, plugin, false);
                    execution = CompletableFuture.completedFuture(null);
                }
                case "restart" -> {
                    reconnectDatabase(source, plugin, true);
                    execution = CompletableFuture.completedFuture(null);
                }
                default -> {
                    sendHelp(source);
                    execution = CompletableFuture.completedFuture(null);
                }
            }
        }

        return execution.thenApply(ignored -> source.messages.stream()
                .map(WhitelistCommand::plainText)
                .toList());
    }

    private static int sendHelp(CommandSource source) {
        source.sendMessage(Component.text("Whitelist-Befehle:", NamedTextColor.GOLD));
        source.sendMessage(commandHelp("/whitelist help", "zeigt diese Hilfe"));
        source.sendMessage(commandHelp("/whitelist add <Spielername|Gamertag|UUID> [Grund]",
                "fügt einen Spieler hinzu; Gamertags mit Leerzeichen in Anführungszeichen"));
        source.sendMessage(commandHelp("/whitelist remove <Spielername|Gamertag|UUID>",
                "entfernt einen Spieler"));
        source.sendMessage(commandHelp("/whitelist list [Seite]", "zeigt aktive Whitelist-Spieler an"));
        source.sendMessage(commandHelp("/whitelist enable", "aktiviert die Whitelist"));
        source.sendMessage(commandHelp("/whitelist disable", "deaktiviert die Whitelist"));
        source.sendMessage(commandHelp("/whitelist status", "zeigt den Whitelist-Status"));
        source.sendMessage(commandHelp("/whitelist reload", "lädt Konfiguration und Datenbank neu"));
        source.sendMessage(commandHelp("/whitelist restart", "startet die Datenbankverbindung neu"));
        source.sendMessage(Component.text("Aliase: /wh, /whpl", NamedTextColor.GRAY));
        return Command.SINGLE_SUCCESS;
    }

    private static Component commandHelp(String command, String description) {
        return Component.text(command, NamedTextColor.YELLOW)
                .append(Component.text(" - " + description, NamedTextColor.GRAY));
    }

    private static int addPlayer(CommandSource source, VelocityPlugin plugin, String input, String reason) {
        CompletableFuture<Integer> execution = addPlayerAsync(source, plugin, input, reason);
        return execution.isDone() ? execution.getNow(Command.SINGLE_SUCCESS) : Command.SINGLE_SUCCESS;
    }

    private static CompletableFuture<Integer> addPlayerAsync(
            CommandSource source, VelocityPlugin plugin, String input, String reason) {
        Optional<PlayerIdentity> identity = resolvePlayer(plugin, input);
        if (identity.isPresent()) {
            return CompletableFuture.completedFuture(persistPlayer(source, plugin, identity.get(), reason)
                    ? Command.SINGLE_SUCCESS
                    : 0);
        }

        if (!isValidPlayerName(plugin, input)) {
            source.sendMessage(Component.text(
                    "Ungültiger Spielername oder UUID.",
                    NamedTextColor.RED));
            return CompletableFuture.completedFuture(0);
        }

        source.sendMessage(Component.text("Minecraft-Profil wird abgefragt: " + input, NamedTextColor.YELLOW));
        return fetchPlayerProfile(plugin, input).toCompletableFuture().handle((resolved, error) -> {
            if (error != null) {
                reportLookupError(source, plugin, input, error);
                return 0;
            } else if (resolved.isEmpty()) {
                source.sendMessage(Component.text(
                        "Für diesen Namen wurde kein Minecraft-Profil gefunden.", NamedTextColor.RED));
                return 0;
            } else {
                return persistPlayer(source, plugin, resolved.get(), reason)
                        ? Command.SINGLE_SUCCESS
                        : 0;
            }
        });
    }

    private static boolean persistPlayer(
            CommandSource source, VelocityPlugin plugin, PlayerIdentity player, String reason) {
        String addedBy = source instanceof Player commandSender
                ? commandSender.getUsername()
                : source instanceof CapturingCommandSource commandSender
                        ? commandSender.carrier.getUsername()
                        : "Konsole";
        boolean added = plugin.getDatabaseManager().addPlayerToWhitelist(
                player.uuid(), player.username(), addedBy, System.currentTimeMillis(), 0, reason);
        if (!added) {
            source.sendMessage(Component.text("Spieler konnte nicht hinzugefügt werden. Details stehen im Server-Log.",
                    NamedTextColor.RED));
            return false;
        }

        source.sendMessage(Component.text(player.username() + " wurde zur Whitelist hinzugefügt.", NamedTextColor.GREEN));
        return true;
    }

    private static int removePlayer(CommandSource source, VelocityPlugin plugin, String input) {
        CompletableFuture<Integer> execution = removePlayerAsync(source, plugin, input);
        return execution.isDone() ? execution.getNow(Command.SINGLE_SUCCESS) : Command.SINGLE_SUCCESS;
    }

    private static CompletableFuture<Integer> removePlayerAsync(
            CommandSource source, VelocityPlugin plugin, String input) {
        Optional<PlayerIdentity> identity = resolvePlayer(plugin, input);
        if (identity.isPresent()) {
            return CompletableFuture.completedFuture(removeResolvedPlayer(source, plugin, identity.get())
                    ? Command.SINGLE_SUCCESS
                    : 0);
        }

        if (!isValidPlayerName(plugin, input)) {
            source.sendMessage(Component.text(
                    "Ungültiger Spielername oder UUID.",
                    NamedTextColor.RED));
            return CompletableFuture.completedFuture(0);
        }

        source.sendMessage(Component.text("Minecraft-Profil wird abgefragt: " + input, NamedTextColor.YELLOW));
        return fetchPlayerProfile(plugin, input).toCompletableFuture().handle((resolved, error) -> {
            if (error != null) {
                reportLookupError(source, plugin, input, error);
                return 0;
            } else if (resolved.isEmpty()) {
                source.sendMessage(Component.text(
                        "Für diesen Namen wurde kein Minecraft-Profil gefunden.", NamedTextColor.RED));
                return 0;
            } else {
                return removeResolvedPlayer(source, plugin, resolved.get())
                        ? Command.SINGLE_SUCCESS
                        : 0;
            }
        });
    }

    private static boolean removeResolvedPlayer(
            CommandSource source, VelocityPlugin plugin, PlayerIdentity player) {
        if (!plugin.getDatabaseManager().removePlayerFromWhitelist(player.uuid())) {
            source.sendMessage(Component.text(
                    player.username() + " steht nicht auf der Whitelist oder konnte nicht entfernt werden.",
                    NamedTextColor.RED));
            return false;
        }

        source.sendMessage(Component.text(player.username() + " wurde von der Whitelist entfernt.", NamedTextColor.GREEN));
        return true;
    }

    private static int listPlayers(CommandSource source, VelocityPlugin plugin, int pageNumber) {
        try {
            DatabaseManager.WhitelistPage page =
                    plugin.getDatabaseManager().getWhitelistPage(pageNumber, LIST_PAGE_SIZE);
            if (page.totalCount() == 0) {
                source.sendMessage(Component.text("Es stehen keine Spieler auf der Whitelist.",
                        NamedTextColor.YELLOW));
                return Command.SINGLE_SUCCESS;
            }
            if (page.entries().isEmpty()) {
                source.sendMessage(Component.text(
                        "Diese Seite existiert nicht. Verfügbare Seiten: 1-" + page.totalPages() + ".",
                        NamedTextColor.RED));
                return 0;
            }

            source.sendMessage(Component.text(
                    "Whitelist-Spieler (" + page.totalCount() + " insgesamt, Seite "
                            + page.page() + "/" + page.totalPages() + "):",
                    NamedTextColor.GOLD));
            for (var entry : page.entries()) {
                source.sendMessage(Component.text("- " + entry.username(), NamedTextColor.YELLOW)
                        .append(Component.text(" (" + entry.uuid() + ")", NamedTextColor.GRAY)));
            }
            if (page.page() < page.totalPages()) {
                source.sendMessage(Component.text(
                        "Nächste Seite: /wh list " + (page.page() + 1),
                        NamedTextColor.GRAY));
            }
            return Command.SINGLE_SUCCESS;
        } catch (java.sql.SQLException e) {
            plugin.getLogger().error("Whitelist konnte nicht aufgelistet werden.", e);
            source.sendMessage(Component.text(
                    "Whitelist konnte nicht geladen werden. Details stehen im Server-Log.",
                    NamedTextColor.RED));
            return 0;
        }
    }

    private static Optional<PlayerIdentity> resolvePlayer(VelocityPlugin plugin, String input) {
        UUID uuid;
        try {
            uuid = UUID.fromString(input);
        } catch (IllegalArgumentException ignored) {
            Optional<PlayerIdentity> javaPlayer = plugin.getServer().getPlayer(input)
                    .map(player -> new PlayerIdentity(player.getUniqueId(), player.getUsername()));
            if (javaPlayer.isPresent() || !plugin.getServer().getPluginManager().isLoaded("floodgate")) {
                return javaPlayer;
            }
            return FloodgateSupport.resolveOnline(input);
        }

        String username = plugin.getServer().getPlayer(uuid)
                .map(Player::getUsername)
                .orElse(uuid.toString());
        return Optional.of(new PlayerIdentity(uuid, username));
    }

    private static boolean isValidPlayerName(VelocityPlugin plugin, String input) {
        if (PLAYER_NAME_PATTERN.matcher(input).matches()) {
            return true;
        }
        return plugin.getServer().getPluginManager().isLoaded("floodgate")
                && FloodgateSupport.isValidGamertag(input);
    }

    private static void reportLookupError(
            CommandSource source, VelocityPlugin plugin, String username, Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null
                ? error.getCause()
                : error;
        plugin.getLogger().error("Minecraft-Profil konnte nicht abgefragt werden: " + username, cause);
        source.sendMessage(Component.text(
                "Die Minecraft-UUID konnte nicht abgefragt werden. Details stehen im Server-Log.",
                NamedTextColor.RED));
    }

    private static CompletionStage<Optional<PlayerIdentity>> fetchPlayerProfile(
            VelocityPlugin plugin, String username) {
        if (!plugin.getServer().getPluginManager().isLoaded("floodgate")) {
            return MinecraftProfileLookup.lookup(username);
        }

        return FloodgateSupport.resolveGamertag(username).thenCompose(resolved -> resolved.isPresent()
                ? CompletableFuture.completedFuture(resolved)
                : MinecraftProfileLookup.lookup(username));
    }

    private static int setWhitelistEnabled(CommandSource source, DatabaseManager databaseManager, boolean enabled) {
        if (!databaseManager.setWhitelistEnabled(enabled)) {
            source.sendMessage(Component.text("Whitelist-Status konnte nicht gespeichert werden.",
                    NamedTextColor.RED));
            return 0;
        }

        String message = enabled ? "Whitelist wurde aktiviert." : "Whitelist wurde deaktiviert.";
        source.sendMessage(Component.text(message, NamedTextColor.GREEN));
        return Command.SINGLE_SUCCESS;
    }

    private static int showStatus(CommandSource source, DatabaseManager databaseManager) {
        if (!databaseManager.isConnected()) {
            source.sendMessage(Component.text(
                    "Der Whitelist-Status ist nicht verfügbar, weil die Datenbank nicht verbunden ist.",
                    NamedTextColor.RED));
            return 0;
        }

        boolean enabled = databaseManager.isWhitelistEnabled();
        String message = enabled ? "Whitelist ist aktiviert." : "Whitelist ist deaktiviert.";
        source.sendMessage(Component.text(message, enabled ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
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
            return Command.SINGLE_SUCCESS;
        }

        source.sendMessage(Component.text(
                "Die Whitelist-Datenbank konnte nicht verbunden werden. Details stehen im Server-Log.",
                NamedTextColor.RED));
        return 0;
    }

    private static String plainText(Component component) {
        StringBuilder text = new StringBuilder();
        appendPlainText(component, text);
        return text.toString();
    }

    private static void appendPlainText(Component component, StringBuilder text) {
        if (component instanceof TextComponent textComponent) {
            text.append(textComponent.content());
        }
        component.children().forEach(child -> appendPlainText(child, text));
    }

    private static final class CapturingCommandSource implements CommandSource {
        private final Player carrier;
        private final List<Component> messages = Collections.synchronizedList(new ArrayList<>());

        private CapturingCommandSource(Player carrier) {
            this.carrier = carrier;
        }

        @Override
        public void sendMessage(Component message) {
            messages.add(message);
        }

        @Override
        public Tristate getPermissionValue(String permission) {
            return carrier.getPermissionValue(permission);
        }
    }
}
