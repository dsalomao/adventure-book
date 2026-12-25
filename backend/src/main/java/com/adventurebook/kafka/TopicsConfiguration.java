package com.adventurebook.kafka;

import com.adventurebook.player.Logins;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

import java.time.Duration;

/** Creates the topics at startup. Each has one replica because the setup has a single broker. */
@Configuration
class TopicsConfiguration {

    private static final int PARTITIONS = 3;

    @Bean
    KafkaAdmin.NewTopics topics() {
        return new KafkaAdmin.NewTopics(
                topic(Topics.GAME_COMMANDS, Duration.ofDays(7)),
                // The history of the games is nowhere else, so it must never expire.
                topic(Topics.GAME_EVENTS).config(TopicConfig.RETENTION_MS_CONFIG, "-1").build(),
                topic(Topics.GAME_REPLIES, Duration.ofHours(1)),
                topic(Topics.GAME_COMMANDS_DLQ, Duration.ofDays(30)),
                // The accounts are kept in their store, so nothing needs these copies of the hashes for long.
                topic(Topics.ACCOUNT_COMMANDS, Duration.ofHours(1)),
                topic(Topics.ACCOUNT_REPLIES, Duration.ofHours(1)),
                // Compacting removes the logins that players ended, and the retention those that are too old.
                TopicBuilder.name(Topics.LOGINS).partitions(1).replicas(1)
                        .config(TopicConfig.CLEANUP_POLICY_CONFIG, "compact,delete")
                        .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(Logins.LIFETIME.toMillis()))
                        .config(TopicConfig.SEGMENT_MS_CONFIG, String.valueOf(Logins.LIFETIME.toMillis()))
                        .build(),
                TopicBuilder.name(Topics.BOOKS).partitions(1).replicas(1).compact().build());
    }

    private static NewTopic topic(String name, Duration retention) {
        return topic(name)
                .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(retention.toMillis()))
                .build();
    }

    private static TopicBuilder topic(String name) {
        return TopicBuilder.name(name).partitions(PARTITIONS).replicas(1);
    }
}
