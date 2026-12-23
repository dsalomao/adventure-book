package com.adventurebook.kafka;

import org.apache.kafka.common.serialization.Serde;
import org.springframework.kafka.support.serializer.JacksonJsonSerde;

/** Reads and writes messages as JSON. */
final class JsonSerdes {

    private JsonSerdes() {
    }

    /** Leaves Java class names out of the messages, so classes can move without breaking old ones. */
    static <T> Serde<T> of(Class<T> type) {
        return new JacksonJsonSerde<T>(type).noTypeInfo().ignoreTypeHeaders();
    }
}
