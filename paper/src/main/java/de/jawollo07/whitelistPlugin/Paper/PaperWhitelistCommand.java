package de.jawollo07.whitelistPlugin.Paper;

import de.jawollo07.whitelistPlugin.DatabaseManager;
import de.jawollo07.whitelistPlugin.FloodgateSupport;
import de.jawollo07.whitelistPlugin.MinecraftProfileLookup;
import de.jawollo07.whitelistPlugin.PlayerIdentity;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.logging.Level;
import java.util.regex.Pattern;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class PaperWhitelistCommand implements CommandExecutor {
    private static final int LIST_PAGE_SIZE = 10;
    private static final Pattern PLAYER_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private final WhitelistPaperPlugin plugin;

    public PaperWhitelistCommand(WhitelistPaperPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("whitelist.admin")) {
            sender.sendMessage("Du hast keine Berechtigung für diesen Befehl.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "add" -> addPlayer(sender, args);
            case "remove" -> removePlayer(sender, args);
            case "list" -> listPlayers(sender, args);
            case "enable" -> setWhitelistEnabled(sender, true);
            case "disable" -> setWhitelistEnabled(sender, false);
            case "status" -> showStatus(sender);
            case "reload" -> reconnectDatabase(sender, false);
            case "restart" -> reconnectDatabase(sender, true);
            default -> sendHelp(sender);
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("Whitelist-Befehle:");
        sender.sendMessage("/whitelist add <Spielername|Gamertag|UUID> [Grund]");
        sender.sendMessage("/whitelist remove <Spielername|Gamertag|UUID>");
        sender.sendMessage("/whitelist list [Seite]");
        sender.sendMessage("/whitelist enable | disable | status");
        sender.sendMessage("/whitelist reload (Konfiguration und Datenbank) | restart (nur Datenbank)");
    }

    private void addPlayer(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("Verwendung: /whitelist add <Spielername|Gamertag|UUID> [Grund]");
            return;
        }

        String input = args[1];
        String reason = args.length > 2
                ? String.join(" ", Arrays.copyOfRange(args, 2, args.length))
                : "Manuell hinzugefügt";
        Optional<PlayerIdentity> identity = resolveOnlinePlayer(input);
        if (identity.isPresent()) {
            persistPlayer(sender, identity.get(), reason);
            return;
        }
        if (!isValidPlayerName(input)) {
            sender.sendMessage("Ungültiger Spielername oder UUID.");
            return;
        }

        sender.sendMessage("Minecraft-Profil wird abgefragt: " + input);
        resolveOfflinePlayer(input).whenComplete((resolved, error) -> runOnServerThread(() -> {
            if (error != null) {
                reportLookupError(sender, input, error);
            } else if (resolved.isEmpty()) {
                sender.sendMessage("Für diesen Namen wurde kein Minecraft-Profil gefunden.");
            } else {
                persistPlayer(sender, resolved.get(), reason);
            }
        }));
    }

    private void persistPlayer(CommandSender sender, PlayerIdentity player, String reason) {
        String addedBy = sender instanceof Player commandSender ? commandSender.getName() : "Konsole";
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean added = plugin.getDatabaseManager().addPlayerToWhitelist(
                    player.uuid(), player.username(), addedBy, System.currentTimeMillis(), 0, reason);
            sendOnServerThread(sender, added
                    ? player.username() + " wurde zur Whitelist hinzugefügt."
                    : "Spieler konnte nicht hinzugefügt werden. Details stehen im Server-Log.");
        });
    }

    private void removePlayer(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("Verwendung: /whitelist remove <Spielername|Gamertag|UUID>");
            return;
        }

        String input = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        Optional<PlayerIdentity> identity = resolveOnlinePlayer(input);
        if (identity.isPresent()) {
            removeResolvedPlayer(sender, identity.get());
            return;
        }
        if (!isValidPlayerName(input)) {
            sender.sendMessage("Ungültiger Spielername oder UUID.");
            return;
        }

        sender.sendMessage("Minecraft-Profil wird abgefragt: " + input);
        resolveOfflinePlayer(input).whenComplete((resolved, error) -> runOnServerThread(() -> {
            if (error != null) {
                reportLookupError(sender, input, error);
            } else if (resolved.isEmpty()) {
                sender.sendMessage("Für diesen Namen wurde kein Minecraft-Profil gefunden.");
            } else {
                removeResolvedPlayer(sender, resolved.get());
            }
        }));
    }

    private void removeResolvedPlayer(CommandSender sender, PlayerIdentity player) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean removed = plugin.getDatabaseManager().removePlayerFromWhitelist(player.uuid());
            sendOnServerThread(sender, removed
                    ? player.username() + " wurde von der Whitelist entfernt."
                    : player.username() + " steht nicht auf der Whitelist oder konnte nicht entfernt werden.");
        });
    }

    private void listPlayers(CommandSender sender, String[] args) {
        int pageNumber = 1;
        if (args.length > 1) {
            try {
                pageNumber = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                sender.sendMessage("Die Seite muss eine positive Zahl sein.");
                return;
            }
        }
        if (pageNumber < 1) {
            sender.sendMessage("Die Seite muss eine positive Zahl sein.");
            return;
        }

        int requestedPage = pageNumber;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            List<String> messages = new ArrayList<>();
            try {
                DatabaseManager.WhitelistPage page =
                        plugin.getDatabaseManager().getWhitelistPage(requestedPage, LIST_PAGE_SIZE);
                if (page.totalCount() == 0) {
                    messages.add("Es stehen keine Spieler auf der Whitelist.");
                } else if (page.entries().isEmpty()) {
                    messages.add("Diese Seite existiert nicht. Verfügbare Seiten: 1-"
                            + page.totalPages() + ".");
                } else {
                    messages.add("Whitelist-Spieler (" + page.totalCount() + " insgesamt, Seite "
                            + page.page() + "/" + page.totalPages() + "):");
                    page.entries().forEach(entry ->
                            messages.add("- " + entry.username() + " (" + entry.uuid() + ")"));
                    if (page.page() < page.totalPages()) {
                        messages.add("Nächste Seite: /wh list " + (page.page() + 1));
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Whitelist konnte nicht aufgelistet werden.", e);
                messages.add("Whitelist konnte nicht geladen werden. Details stehen im Server-Log.");
            }
            sendOnServerThread(sender, messages);
        });
    }

    private void setWhitelistEnabled(CommandSender sender, boolean enabled) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean updated = plugin.getDatabaseManager().setWhitelistEnabled(enabled);
            String message = !updated
                    ? "Whitelist-Status konnte nicht gespeichert werden."
                    : enabled ? "Whitelist wurde aktiviert." : "Whitelist wurde deaktiviert.";
            sendOnServerThread(sender, message);
        });
    }

    private void showStatus(CommandSender sender) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            DatabaseManager databaseManager = plugin.getDatabaseManager();
            String message = !databaseManager.isConnected()
                    ? "Der Whitelist-Status ist nicht verfügbar, weil die Datenbank nicht verbunden ist."
                    : databaseManager.isWhitelistEnabled()
                            ? "Whitelist ist aktiviert."
                            : "Whitelist ist deaktiviert.";
            sendOnServerThread(sender, message);
        });
    }

    private void reconnectDatabase(CommandSender sender, boolean restart) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean reconnected = restart
                    ? plugin.getDatabaseManager().reconnect()
                    : plugin.reloadConfiguration();
            if (!reconnected) {
                sendOnServerThread(sender,
                        "Whitelist-Konfiguration oder Datenbank konnte nicht neu geladen werden. Details stehen im Server-Log.");
                return;
            }
            sendOnServerThread(sender, restart
                    ? "Whitelist-Datenbankverbindung wurde neu gestartet."
                    : "Whitelist-Konfiguration und Datenbank wurden neu geladen.");
        });
    }

    private Optional<PlayerIdentity> resolveOnlinePlayer(String input) {
        try {
            UUID uuid = UUID.fromString(input);
            Player onlinePlayer = plugin.getServer().getPlayer(uuid);
            String username = onlinePlayer == null ? uuid.toString() : onlinePlayer.getName();
            return Optional.of(new PlayerIdentity(uuid, username));
        } catch (IllegalArgumentException ignored) {
            Optional<Player> javaPlayer = Optional.ofNullable(plugin.getServer().getPlayerExact(input));
            if (javaPlayer.isPresent()) {
                Player player = javaPlayer.get();
                return Optional.of(new PlayerIdentity(player.getUniqueId(), player.getName()));
            }
            if (plugin.getServer().getPluginManager().isPluginEnabled("floodgate")) {
                return FloodgateSupport.resolveOnline(input);
            }
            return Optional.empty();
        }
    }

    private boolean isValidPlayerName(String input) {
        return PLAYER_NAME_PATTERN.matcher(input).matches()
                || (plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                        && FloodgateSupport.isValidGamertag(input));
    }

    private CompletionStage<Optional<PlayerIdentity>> resolveOfflinePlayer(String username) {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("floodgate")) {
            return MinecraftProfileLookup.lookup(username);
        }
        return FloodgateSupport.resolveGamertag(username).thenCompose(resolved -> resolved.isPresent()
                ? CompletableFuture.completedFuture(resolved)
                : MinecraftProfileLookup.lookup(username));
    }

    private void reportLookupError(CommandSender sender, String input, Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null
                ? error.getCause()
                : error;
        plugin.getLogger().log(Level.SEVERE, "Minecraft-Profil konnte nicht abgefragt werden: " + input, cause);
        sender.sendMessage("Die Minecraft-UUID konnte nicht abgefragt werden. Details stehen im Server-Log.");
    }

    private void runOnServerThread(Runnable task) {
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (plugin.isEnabled()) {
                    task.run();
                }
            });
        }
    }

    private void sendOnServerThread(CommandSender sender, String message) {
        sendOnServerThread(sender, List.of(message));
    }

    private void sendOnServerThread(CommandSender sender, List<String> messages) {
        runOnServerThread(() -> messages.forEach(sender::sendMessage));
    }
}
