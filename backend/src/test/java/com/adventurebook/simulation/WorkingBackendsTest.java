package com.adventurebook.simulation;

import com.adventurebook.kafka.Topics;
import com.adventurebook.simulation.WorkingBackends.Backend;
import org.apache.kafka.clients.admin.MemberAssignment;
import org.apache.kafka.clients.admin.MemberDescription;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaAdmin;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class WorkingBackendsTest {

    /** There is no broker at this address, and none is needed to number the members. */
    private final WorkingBackends backends =
            new WorkingBackends("group", new KafkaAdmin(Map.of("bootstrap.servers", "localhost:1")));

    @AfterEach
    void close() {
        backends.close();
    }

    @Test
    void aBackendKeepsItsNumberAndAFreeNumberIsUsedAgain() {
        assertThat(backends.number(List.of(member("a", 0, 1, 2))))
                .containsExactly(new Backend(1, Set.of(0, 1, 2)));
        assertThat(backends.number(List.of(member("b"), member("a", 0, 1, 2))))
                .containsExactly(new Backend(1, Set.of(0, 1, 2)), new Backend(2, Set.of()));
        assertThat(backends.number(List.of(member("b", 0, 1, 2))))
                .containsExactly(new Backend(2, Set.of(0, 1, 2)));
        assertThat(backends.number(List.of(member("c", 0), member("b", 1, 2))))
                .containsExactly(new Backend(1, Set.of(0)), new Backend(2, Set.of(1, 2)));
    }

    /** Each also has a partition of another topic, which does not count. */
    private static MemberDescription member(String name, int... partitions) {
        Set<TopicPartition> assigned = Stream.concat(
                Stream.of(new TopicPartition(Topics.ACCOUNT_COMMANDS, 0)),
                Arrays.stream(partitions).mapToObj(partition -> new TopicPartition(Topics.GAME_COMMANDS, partition)))
                .collect(Collectors.toSet());
        return new MemberDescription(name + "-member", name, "host", new MemberAssignment(assigned));
    }
}
