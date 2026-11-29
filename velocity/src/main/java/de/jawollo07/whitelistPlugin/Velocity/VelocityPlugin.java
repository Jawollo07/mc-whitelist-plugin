package de.jawollo07.whitelistPlugin.Velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;

import de.jawollo07.whitelistPlugin.DatabaseConfig;
import de.jawollo07.whitelistPlugin.DatabaseManager;
import de.jawollo07.whitelistPlugin.PluginLogger;
import de.jawollo07.whitelistPlugin.Velocity.Commands.WhitelistCommand;
import de.jawollo07.whitelistPlugin.Velocity.Listener.PlayerListener;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.slf4j.Logger;

@Plugin(
  id = "whitelist-plugin", 
  name = "Whitelist Plugin", 
  version = "1.0.0-SNAPSHOT",
  url = "https://github.com/Jawollo07/mc-whitelist-plugin", 
  description = "An Plugin that provide a Whitelist", 
  authors = {"Jawollo07"},
  dependencies = {@Dependency(id = "floodgate", optional = true)}
)

public class VelocityPlugin {

  private final ProxyServer server;
  private final Logger logger;
  private final DatabaseManager databaseManager;
  private final Path configFile;
  private volatile String notWhitelistedMessage;

  @Inject
  public VelocityPlugin(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
    this.server = server;
    this.logger = logger;
    DatabaseConfig databaseConfig;
    this.configFile = dataDirectory.resolve("config.yml");
    try (InputStream defaults = VelocityPlugin.class.getResourceAsStream("/config.yml")) {
      DatabaseConfig.createDefaultIfMissing(configFile, defaults);
      databaseConfig = DatabaseConfig.load(configFile);
    } catch (IOException | IllegalArgumentException e) {
      logger.error("MySQL/MariaDB-Konfiguration konnte nicht geladen werden.", e);
      throw new IllegalStateException("Could not load whitelist config.yml.", e);
    }
    this.databaseManager = new DatabaseManager(databaseConfig, new PluginLogger() {
      @Override
      public void info(String message) {
        VelocityPlugin.this.logger.info(message);
      }

      @Override
      public void error(String message, Throwable error) {
        VelocityPlugin.this.logger.error(message, error);
      }
    });
    this.notWhitelistedMessage = databaseConfig.notWhitelistedMessage();
  }

  @Subscribe
  public void onProxyInitialization(ProxyInitializeEvent event) {
    server.getEventManager().register(this, new PlayerListener(this));
    boolean databaseConnected = databaseManager.connect();
    CommandManager commandManager = server.getCommandManager();
    BrigadierCommand whitelistCommand = WhitelistCommand.createBrigadierCommand(this);
    commandManager.register(
        commandManager.metaBuilder(whitelistCommand).aliases("wh", "whpl").plugin(this).build(),
        whitelistCommand
    );
    if (databaseConnected) {
      logger.info("Whitelist started successfully");
    } else {
      logger.error("Whitelist plugin initialized without a database connection. Run /wh reload after fixing the configuration.");
    }
  }

  @Subscribe
  public void onProxyShutdown(ProxyShutdownEvent event){
    databaseManager.disconnect();
    logger.info("Whitelist shutdown succesfully");
  }

  public Logger getLogger() {
    return logger;
  }

  public ProxyServer getServer() {
    return server;
  }

  public DatabaseManager getDatabaseManager(){
    return databaseManager;
  }

  public synchronized boolean reloadConfiguration() {
    try {
      DatabaseConfig updatedConfig = DatabaseConfig.load(configFile);
      if (!databaseManager.reconfigure(updatedConfig)) {
        return false;
      }
      notWhitelistedMessage = updatedConfig.notWhitelistedMessage();
      return true;
    } catch (IOException | IllegalArgumentException e) {
      logger.error("MySQL/MariaDB-Konfiguration konnte nicht neu geladen werden.", e);
      return false;
    }
  }

  public Component getNotWhitelistedMessage(String playerName) {
    return MiniMessage.miniMessage().deserialize(
        notWhitelistedMessage, Placeholder.unparsed("player", playerName));
  }
}