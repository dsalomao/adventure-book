package com.adventurebook.kafka;

import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class AccountTopologyTest {

    @Test
    void onlyTheFirstAccountGetsAName(@TempDir Path stateDir) {
        var builder = new StreamsBuilder();
        AccountTopology.build(builder);
        var config = new Properties();
        config.put(StreamsConfig.STATE_DIR_CONFIG, stateDir.toString());

        try (var driver = new TopologyTestDriver(builder.build(), config)) {
            var commands = driver.createInputTopic(
                    Topics.ACCOUNT_COMMANDS, new StringSerializer(), new StringSerializer());
            var replies = driver.createOutputTopic(
                    Topics.ACCOUNT_REPLIES, new StringDeserializer(), new StringDeserializer());
            String first = """
                    {"playerId":"3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11","name":"Ines","passwordHash":"first"}""";
            commands.pipeInput("ines", first);
            commands.pipeInput("ines", first.replace("first", "second"));

            assertThat(replies.readValuesToList()).containsExactly("{\"created\":true}", "{\"created\":false}");
            assertThat(driver.getKeyValueStore(AccountTopology.ACCOUNTS_STORE).get("ines").toString())
                    .contains("first");
        }
    }
}
