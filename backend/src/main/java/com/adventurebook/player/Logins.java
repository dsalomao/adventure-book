package com.adventurebook.player;

import java.time.Duration;
import java.util.Optional;

/** Who is logged in, wherever that is stored. */
public interface Logins {

    /** How long a login lasts. */
    Duration LIFETIME = Duration.ofHours(24);

    /**
     * Logs a player in.
     *
     * @return a secret that nobody can guess. Whoever has it is this player
     * @throws AccountsUnavailableException when it is not known whether the login was stored
     */
    String open(Player player);

    /**
     * Finds the player who has a secret, unless they logged out or the login is too old.
     *
     * @throws AccountsUnavailableException when it is not known now whether the login exists
     */
    Optional<Player> find(String secret);

    /**
     * Logs a player out. Does nothing when there is no such login.
     *
     * @throws AccountsUnavailableException when it is not known whether the login has ended
     */
    void close(String secret);
}
