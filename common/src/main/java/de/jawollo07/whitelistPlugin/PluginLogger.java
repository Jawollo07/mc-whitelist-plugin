package de.jawollo07.whitelistPlugin;

public interface PluginLogger {
    void info(String message);

    void error(String message, Throwable error);
}
