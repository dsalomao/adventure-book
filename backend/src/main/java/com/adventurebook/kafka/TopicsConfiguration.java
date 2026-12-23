package com.adventurebook.kafka;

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

    private static final int GAME_PARTITIONS = 3;

    @Bean
    KafkaAdmin.NewTopics topics() {
        return new KafkaAdmin.NewTopics(
                gameTopic(Topics.GAME_COMMANDS, Duration.ofDays(7)),
                // Games live only in Kafka, so their events must never expire.
                gameTopic(Topics.GAME_EVENTS).config(TopicConfig.RETENTION_MS_CONFIG, "-1").build(),
                gameTopic(Topics.GAME_REPLIES, Duration.ofHours(1)),
                gameTopic(Topics.GAME_COMMANDS_DLQ, Duration.ofDays(30)),
                TopicBuilder.name(Topics.BOOKS).partitions(1).replicas(1).compact().build());
    }

    private static NewTopic gameTopic(String name, Duration retention) {
        return gameTopic(name)
                .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(retention.toMillis()))
                .build();
    }

    private static TopicBuilder gameTopic(String name) {
        return TopicBuilder.name(name).partitions(GAME_PARTITIONS).replicas(1);
    }
}
