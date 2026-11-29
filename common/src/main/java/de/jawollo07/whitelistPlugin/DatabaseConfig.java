package de.jawollo07.whitelistPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.Objects;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

public record DatabaseConfig(String url, String username, String password, String notWhitelistedMessage) {
    private static final String DEFAULT_NOT_WHITELISTED_MESSAGE =
            "<red>Du stehst nicht auf der Whitelist, <player>!</red>";

    public DatabaseConfig {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(password, "password");
        Objects.requireNonNull(notWhitelistedMessage, "notWhitelistedMessage");
        if (!url.startsWith("jdbc:mariadb://")) {
            throw new IllegalArgumentException("The database URL must start with jdbc:mariadb://.");
        }
    }

    @Override
    public String toString() {
        return "DatabaseConfig[url=" + url + ", username=" + username + ", password=<redacted>]";
    }

    public static void createDefaultIfMissing(Path configFile, InputStream defaults) throws IOException {
        Path parent = configFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (Files.notExists(configFile)) {
            if (defaults == null) {
                throw new IOException("The bundled default config.yml is missing.");
            }
            Files.copy(defaults, configFile);
        }
    }

    public static DatabaseConfig load(Path configFile) throws IOException {
        Object loaded;
        try (InputStream input = Files.newInputStream(configFile)) {
            loaded = new Load(LoadSettings.builder().build()).loadFromInputStream(input);
        } catch (YamlEngineException e) {
            throw new IllegalArgumentException("config.yml is not valid YAML.", e);
        }

        if (!(loaded instanceof Map<?, ?> root)) {
            throw new IllegalArgumentException("config.yml must contain a database section.");
        }
        if (!root.containsKey("messages")) {
            appendDefaultMessageSection(configFile);
        }
        if (!(root.get("database") instanceof Map<?, ?> database)) {
            throw new IllegalArgumentException("config.yml must contain a database section.");
        }
        return new DatabaseConfig(
                requiredString(database, "url"),
                requiredString(database, "username"),
                requiredString(database, "password"),
                optionalNotWhitelistedMessage(root));
    }

    private static void appendDefaultMessageSection(Path configFile) throws IOException {
        Files.writeString(
                configFile,
                "\nmessages:\n  not-whitelisted: \"" + DEFAULT_NOT_WHITELISTED_MESSAGE + "\"\n",
                StandardCharsets.UTF_8,
                StandardOpenOption.APPEND);
    }

    private static String optionalNotWhitelistedMessage(Map<?, ?> root) {
        Object value = root.get("messages");
        if (value == null) {
            return DEFAULT_NOT_WHITELISTED_MESSAGE;
        }
        if (!(value instanceof Map<?, ?> messages)) {
            throw new IllegalArgumentException("messages must be a section in config.yml.");
        }

        Object message = messages.get("not-whitelisted");
        if (message == null) {
            return DEFAULT_NOT_WHITELISTED_MESSAGE;
        }
        if (!(message instanceof String text)) {
            throw new IllegalArgumentException("messages.not-whitelisted must be a string.");
        }
        return text;
    }

    private static String requiredString(Map<?, ?> database, String key) {
        Object value = database.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("database." + key + " must be set in config.yml.");
        }
        return text;
    }
}
