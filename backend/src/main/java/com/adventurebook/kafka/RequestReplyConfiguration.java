package com.adventurebook.kafka;

import com.adventurebook.game.GameCommand;
import com.adventurebook.game.GameReply;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.KafkaMessageListenerContainer;
import org.springframework.kafka.requestreply.ReplyingKafkaTemplate;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Configuration
class RequestReplyConfiguration {

    private static final Duration REPLY_TIMEOUT = Duration.ofSeconds(3);

    /** The factories hold Spring Boot's own Kafka settings, such as the address of the broker. */
    @Bean
    ReplyingKafkaTemplate<String, GameCommand, GameReply> gameCommandsTemplate(
            ProducerFactory<?, ?> producerDefaults, ConsumerFactory<?, ?> consumerDefaults) {
        var template = new ReplyingKafkaTemplate<>(
                commandProducer(producerDefaults), replyListener(consumerDefaults));
        template.setDefaultReplyTimeout(REPLY_TIMEOUT);
        // Every running backend reads all replies, so most of them can belong to another one.
        template.setSharedReplyTopic(true);
        return template;
    }

    private static ProducerFactory<String, GameCommand> commandProducer(ProducerFactory<?, ?> defaults) {
        Map<String, Object> config = new HashMap<>(defaults.getConfigurationProperties());
        // Sending waits a minute by default when the broker is away, long after the player gave up.
        config.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, REPLY_TIMEOUT.toMillis());
        return new DefaultKafkaProducerFactory<>(
                config, new StringSerializer(), JsonSerdes.of(GameCommand.class).serializer());
    }

    private static KafkaMessageListenerContainer<String, GameReply> replyListener(ConsumerFactory<?, ?> defaults) {
        Map<String, Object> config = new HashMap<>(defaults.getConfigurationProperties());
        // A group of its own for each backend, because the reply must reach the one that is waiting.
        config.put(ConsumerConfig.GROUP_ID_CONFIG, "game-replies-" + UUID.randomUUID());
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");
        // A reply counts only once the game and its event are committed with it.
        config.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
        var consumerFactory = new DefaultKafkaConsumerFactory<>(config, new StringDeserializer(),
                new ErrorHandlingDeserializer<>(JsonSerdes.of(GameReply.class).deserializer()));
        return new KafkaMessageListenerContainer<>(consumerFactory, new ContainerProperties(Topics.GAME_REPLIES));
    }
}
