package com.adventurebook.kafka;

import com.adventurebook.player.Account;
import com.adventurebook.player.Accounts;
import com.adventurebook.player.AccountsUnavailableException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.requestreply.ReplyingKafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.ExecutionException;

/** Creates accounts with a command and a reply, like the games, and reads them from their store. */
@Component
class KafkaAccounts implements Accounts {

    private final ReplyingKafkaTemplate<String, Account, AccountReply> kafka;
    private final StateStores stores;

    KafkaAccounts(ReplyingKafkaTemplate<String, Account, AccountReply> kafka, StateStores stores) {
        this.kafka = kafka;
        this.stores = stores;
    }

    @Override
    public boolean create(Account account) {
        try {
            return kafka.sendAndReceive(new ProducerRecord<>(
                            Topics.ACCOUNT_COMMANDS, Account.keyOf(account.name()), account))
                    .get()
                    .value()
                    .created();
        } catch (ExecutionException | KafkaException e) {
            throw new AccountsUnavailableException("No reply to a new account", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AccountsUnavailableException("No reply to a new account", e);
        }
    }

    @Override
    public Optional<Account> findByName(String name) {
        try {
            return stores.find(AccountTopology.ACCOUNTS_STORE, Account.keyOf(name), Account.class);
        } catch (InvalidStateStoreException e) {
            throw new AccountsUnavailableException("The accounts cannot be read now", e);
        }
    }
}
