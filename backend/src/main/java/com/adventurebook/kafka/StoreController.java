package com.adventurebook.kafka;

import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets the other backends read the part of the stores that is here. It checks no login and gives out
 * password hashes, so only backends may reach it: it is not under /api, which is all that the web
 * server passes on, and it does not exist when there is a single backend.
 */
@RestController
@RequestMapping(StoreController.PATH)
@ConditionalOnProperty("spring.kafka.streams.properties." + StreamsConfig.APPLICATION_SERVER_CONFIG)
class StoreController {

    static final String PATH = "/internal/stores";

    private final StateStores stores;

    StoreController(StateStores stores) {
        this.stores = stores;
    }

    /** 204 means that the key does not exist. A 404 could also come from something else at this address. */
    @GetMapping("/{storeName}")
    ResponseEntity<byte[]> find(@PathVariable String storeName, @RequestParam String key) {
        return stores.findHere(storeName, key)
                .map(value -> ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(json(storeName, value)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @ExceptionHandler
    ResponseEntity<Void> unavailable(InvalidStateStoreException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }

    @SuppressWarnings("unchecked")
    private static byte[] json(String storeName, Object value) {
        try (var serde = (Serde<Object>) JsonSerdes.of(value.getClass())) {
            return serde.serializer().serialize(storeName, value);
        }
    }
}
