package de.jawollo07.whitelistPlugin;

import org.geysermc.floodgate.api.FloodgateApi;
import org.geysermc.floodgate.api.player.FloodgatePlayer;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;

public final class FloodgateSupport {
    private static final Pattern GAMERTAG_PATTERN = Pattern.compile("[A-Za-z0-9_ ]{1,16}");

    private FloodgateSupport() {
    }

    public static boolean isValidGamertag(String name) {
        return GAMERTAG_PATTERN.matcher(name).matches() && !name.isBlank();
    }

    public static Optional<PlayerIdentity> resolveOnline(String name) {
        return FloodgateApi.getInstance().getPlayers().stream()
                .filter(player -> matches(player, name))
                .findFirst()
                .map(player -> new PlayerIdentity(
                        player.getCorrectUniqueId(),
                        player.getCorrectUsername()));
    }

    public static CompletionStage<Optional<PlayerIdentity>> resolveGamertag(String gamertag) {
        FloodgateApi api = FloodgateApi.getInstance();
        return api.getUuidFor(gamertag).thenCompose(bedrockUuid -> {
            if (bedrockUuid == null) {
                return CompletableFuture.completedFuture(Optional.empty());
            }

            if (!api.getPlayerLink().isEnabled()) {
                return CompletableFuture.completedFuture(
                        Optional.of(new PlayerIdentity(bedrockUuid, gamertag)));
            }

            return api.getPlayerLink().getLinkedPlayer(bedrockUuid)
                    .thenApply(linkedPlayer -> {
                        if (linkedPlayer == null) {
                            return Optional.of(new PlayerIdentity(bedrockUuid, gamertag));
                        }
                        return Optional.of(new PlayerIdentity(
                                linkedPlayer.getJavaUniqueId(),
                                linkedPlayer.getJavaUsername()));
                    });
        });
    }

    private static boolean matches(FloodgatePlayer player, String name) {
        return player.getUsername().equalsIgnoreCase(name)
                || player.getJavaUsername().equalsIgnoreCase(name)
                || player.getCorrectUsername().equalsIgnoreCase(name);
    }
}
