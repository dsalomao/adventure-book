package com.adventurebook.player;

import java.util.Optional;

/** The players who can log in, wherever they are stored. */
public interface Accounts {

    /**
     * Stores a new account, unless its name is taken.
     *
     * @return false when the name is taken
     * @throws AccountsUnavailableException when it is not known whether the account was stored
     */
    boolean create(Account account);

    /** @throws AccountsUnavailableException when it is not known now whether the account exists */
    Optional<Account> findByName(String name);
}
