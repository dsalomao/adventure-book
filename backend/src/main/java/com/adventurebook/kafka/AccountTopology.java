package com.adventurebook.kafka;

import com.adventurebook.kafka.KafkaLogins.StoredLogin;
import com.adventurebook.player.Account;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.processor.api.ContextualProcessor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.Record;
import org.apache.kafka.streams.state.KeyValueStore;
import org.apache.kafka.streams.state.Stores;

/**
 * Stores each new account whose name is free. The commands are keyed by name, so two players who ask
 * for the same name at the same moment are handled one after the other, and only the first gets it.
 */
final class AccountTopology {

    /** The accounts, by name in lower case. */
    static final String ACCOUNTS_STORE = "accounts";

    /** The logins, by the hash of their secret. */
    static final String LOGINS_STORE = "logins";

    private AccountTopology() {
    }

    static void build(StreamsBuilder builder) {
        builder.addStateStore(Stores.keyValueStoreBuilder(
                Stores.persistentKeyValueStore(ACCOUNTS_STORE), Serdes.String(), JsonSerdes.of(Account.class)));

        builder.stream(Topics.ACCOUNT_COMMANDS, Consumed.with(Serdes.String(), JsonSerdes.of(Account.class)))
                .process(AccountProcessor::new, ACCOUNTS_STORE)
                .to(Topics.ACCOUNT_REPLIES, Produced.with(Serdes.String(), JsonSerdes.of(AccountReply.class)));

        // Every backend holds all logins, because any of them can get the next request of a player.
        builder.globalTable(Topics.LOGINS, Consumed.with(Serdes.String(), JsonSerdes.of(StoredLogin.class)),
                Materialized.as(Stores.inMemoryKeyValueStore(LOGINS_STORE)));
    }

    private static class AccountProcessor extends ContextualProcessor<String, Account, String, AccountReply> {

        private KeyValueStore<String, Account> accounts;

        @Override
        public void init(ProcessorContext<String, AccountReply> context) {
            super.init(context);
            accounts = context.getStateStore(ACCOUNTS_STORE);
        }

        @Override
        public void process(Record<String, Account> command) {
            boolean created = accounts.putIfAbsent(command.key(), command.value()) == null;
            // Keeps the headers, which tell the waiting request that this reply is its own.
            context().forward(command.withValue(new AccountReply(created)));
        }
    }
}
