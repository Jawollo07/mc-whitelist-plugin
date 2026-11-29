package de.jawollo07.whitelistPlugin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;

public final class MinecraftProfileLookup {
    private static final String PROFILE_LOOKUP_URL = "https://api.mojang.com/users/profiles/minecraft/";
    private static final Pattern USERNAME_PATTERN = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private MinecraftProfileLookup() {
    }

    public static CompletionStage<Optional<PlayerIdentity>> lookup(String username) {
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("Invalid Java player name: " + username));
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(PROFILE_LOOKUP_URL + username))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .GET()
                .build();

        return HTTP_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> parseResponse(response.statusCode(), response.body()));
    }

    private static Optional<PlayerIdentity> parseResponse(int statusCode, String body) {
        if (statusCode == 204 || statusCode == 404) {
            return Optional.empty();
        }
        if (statusCode != 200) {
            throw new IllegalStateException("Minecraft profile API returned HTTP " + statusCode);
        }

        JsonElement json = JsonParser.parseString(body);
        if (!json.isJsonObject()) {
            throw new IllegalStateException("Minecraft profile API returned invalid JSON.");
        }

        JsonObject profile = json.getAsJsonObject();
        JsonElement idElement = profile.get("id");
        JsonElement nameElement = profile.get("name");
        if (idElement == null || !idElement.isJsonPrimitive()
                || !idElement.getAsJsonPrimitive().isString()
                || nameElement == null || !nameElement.isJsonPrimitive()
                || !nameElement.getAsJsonPrimitive().isString()) {
            throw new IllegalStateException("Minecraft profile response is missing id or name.");
        }

        String id = idElement.getAsString();
        if (!id.matches("[0-9a-fA-F]{32}")) {
            throw new IllegalStateException("Minecraft profile response contains an invalid UUID.");
        }
        UUID uuid = UUID.fromString(
                id.substring(0, 8) + "-" + id.substring(8, 12) + "-"
                        + id.substring(12, 16) + "-" + id.substring(16, 20) + "-"
                        + id.substring(20));
        return Optional.of(new PlayerIdentity(uuid, nameElement.getAsString()));
    }
}
