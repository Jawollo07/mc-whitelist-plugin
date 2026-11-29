package de.jawollo07.whitelistPlugin.Paper;

import de.jawollo07.whitelistPlugin.DatabaseConfig;
import de.jawollo07.whitelistPlugin.DatabaseManager;
import de.jawollo07.whitelistPlugin.PluginLogger;
import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Level;
import org.bukkit.plugin.java.JavaPlugin;

public final class WhitelistPaperPlugin extends JavaPlugin {
    private DatabaseManager databaseManager;
    private Path configFile;

    @Override
    public void onEnable() {
        DatabaseConfig databaseConfig;
        try {
            saveDefaultConfig();
            configFile = getDataFolder().toPath().resolve("config.yml");
            databaseConfig = DatabaseConfig.load(configFile);
        } catch (IOException | IllegalArgumentException e) {
            getLogger().log(Level.SEVERE, "MySQL/MariaDB-Konfiguration konnte nicht geladen werden.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        databaseManager = new DatabaseManager(databaseConfig, new PluginLogger() {
            @Override
            public void info(String message) {
                getLogger().info(message);
            }

            @Override
            public void error(String message, Throwable error) {
                getLogger().log(Level.SEVERE, message, error);
            }
        });
        if (!databaseManager.connect()) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        org.bukkit.command.PluginCommand command = getCommand("whitelist");
        if (command == null) {
            throw new IllegalStateException("The whitelist command is missing from plugin.yml.");
        }
        command.setExecutor(new PaperWhitelistCommand(this));
    }

    @Override
    public void onDisable() {
        if (databaseManager != null) {
            databaseManager.disconnect();
        }
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public synchronized boolean reloadConfiguration() {
        if (databaseManager == null || configFile == null) {
            return false;
        }

        try {
            DatabaseConfig updatedConfig = DatabaseConfig.load(configFile);
            return databaseManager.reconfigure(updatedConfig);
        } catch (IOException | IllegalArgumentException e) {
            getLogger().log(Level.SEVERE, "MySQL/MariaDB-Konfiguration konnte nicht neu geladen werden.", e);
            return false;
        }
    }
}