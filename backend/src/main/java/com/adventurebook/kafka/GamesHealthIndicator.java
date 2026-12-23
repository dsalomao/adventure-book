package com.adventurebook.kafka;

import org.apache.kafka.streams.KafkaStreams;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.kafka.requestreply.ReplyingKafkaTemplate;
import org.springframework.stereotype.Component;

/** Reports whether commands get an answer. After a start, the games are loaded from Kafka first. */
@Component
class GamesHealthIndicator extends AbstractHealthIndicator {

    private final StreamsBuilderFactoryBean streams;
    private final ReplyingKafkaTemplate<?, ?, ?> template;

    GamesHealthIndicator(StreamsBuilderFactoryBean streams, ReplyingKafkaTemplate<?, ?, ?> template) {
        super("The state of the games is unknown");
        this.streams = streams;
        this.template = template;
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        KafkaStreams kafkaStreams = streams.getKafkaStreams();
        boolean gamesLoaded = kafkaStreams != null && kafkaStreams.state() == KafkaStreams.State.RUNNING;
        var replyPartitions = template.getAssignedReplyTopicPartitions();
        boolean receivesReplies = replyPartitions != null && !replyPartitions.isEmpty();

        builder.status(gamesLoaded && receivesReplies ? Status.UP : Status.DOWN);
    }
}
