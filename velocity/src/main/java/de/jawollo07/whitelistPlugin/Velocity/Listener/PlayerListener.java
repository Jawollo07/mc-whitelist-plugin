package de.jawollo07.whitelistPlugin.Velocity.Listener;

import de.jawollo07.whitelistPlugin.DatabaseManager;
import de.jawollo07.whitelistPlugin.WhitelistEntry;
import de.jawollo07.whitelistPlugin.Velocity.VelocityPlugin;

import java.util.UUID;

import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.ResultedEvent;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;

public class PlayerListener {
    private final VelocityPlugin plugin;
    private final DatabaseManager databaseManager;

    public PlayerListener(VelocityPlugin plugin) {
        this.plugin = plugin;
        this.databaseManager = plugin.getDatabaseManager();
    }

    @Subscribe
    public EventTask onLogin(LoginEvent event) {
        return EventTask.async(() -> {
            if (!databaseManager.isWhitelistEnabled()) {
                return;
            }

            UUID uuid = event.getPlayer().getUniqueId();

            if (!databaseManager.isPlayerWhitelisted(uuid)) {
                event.setResult(ResultedEvent.ComponentResult.denied(
                        plugin.getNotWhitelistedMessage(event.getPlayer().getUsername())));
                return;
            }
            WhitelistEntry whitelistEntry = databaseManager.getPlayerInfo(uuid);
            if (whitelistEntry != null) {
                plugin.getLogger().info(whitelistEntry.uuid());
                plugin.getLogger().info(whitelistEntry.username());
            }
        });
    }
}
