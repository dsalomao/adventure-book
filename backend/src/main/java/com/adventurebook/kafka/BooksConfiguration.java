package com.adventurebook.kafka;

import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import java.util.HashMap;
import java.util.Map;

@Configuration
class BooksConfiguration {

    /** The defaults hold Spring Boot's own Kafka settings, such as the address of the broker. */
    @Bean
    KafkaTemplate<String, byte[]> booksTemplate(ProducerFactory<?, ?> defaults) {
        Map<String, Object> config = new HashMap<>(defaults.getConfigurationProperties());
        // Sending waits a minute by default when the broker is away.
        config.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, KafkaAddedBooks.TIMEOUT.toMillis());
        return new KafkaTemplate<>(
                new DefaultKafkaProducerFactory<>(config, new StringSerializer(), new ByteArraySerializer()));
    }
}
