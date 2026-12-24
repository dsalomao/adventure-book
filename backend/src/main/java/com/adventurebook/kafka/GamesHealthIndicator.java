package com.adventurebook.kafka;

import org.apache.kafka.streams.KafkaStreams;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.kafka.requestreply.ReplyingKafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/** Reports whether commands get an answer. After a start, the games are loaded from Kafka first. */
@Component
class GamesHealthIndicator extends AbstractHealthIndicator {

    private final StreamsBuilderFactoryBean streams;
    private final List<ReplyingKafkaTemplate<?, ?, ?>> templates;

    GamesHealthIndicator(StreamsBuilderFactoryBean streams, List<ReplyingKafkaTemplate<?, ?, ?>> templates) {
        super("The state of the games is unknown");
        this.streams = streams;
        this.templates = templates;
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        KafkaStreams kafkaStreams = streams.getKafkaStreams();
        boolean gamesLoaded = kafkaStreams != null && kafkaStreams.state() == KafkaStreams.State.RUNNING;
        boolean receivesReplies = templates.stream().allMatch(GamesHealthIndicator::receivesReplies);

        builder.status(gamesLoaded && receivesReplies ? Status.UP : Status.DOWN);
    }

    private static boolean receivesReplies(ReplyingKafkaTemplate<?, ?, ?> template) {
        var partitions = template.getAssignedReplyTopicPartitions();
        return partitions != null && !partitions.isEmpty();
    }
}
