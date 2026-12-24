package com.adventurebook.player;

import com.adventurebook.player.LoginConfiguration.PlayerResolver;
import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Logins in memory, for tests of controllers. */
public final class TestLogins implements Logins {

    private final Map<String, Player> players = new HashMap<>();

    @Override
    public String open(Player player) {
        String secret = UUID.randomUUID().toString();
        players.put(secret, player);
        return secret;
    }

    @Override
    public Optional<Player> find(String secret) {
        return Optional.ofNullable(players.get(secret));
    }

    @Override
    public void close(String secret) {
        players.remove(secret);
    }

    /** The cookies of a player who is logged in, or of a guest when the player is null. */
    public Cookie cookieOf(Player player) {
        return new Cookie(PlayerController.LOGIN_COOKIE, player == null ? "unknown" : open(player));
    }

    /** Makes the controllers of a test find the player like those of the application. */
    public <B extends StandaloneMockMvcBuilder> B addTo(B builder) {
        builder.setCustomArgumentResolvers(new PlayerResolver(this));
        return builder;
    }
}
