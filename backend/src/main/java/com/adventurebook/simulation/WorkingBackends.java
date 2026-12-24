package com.adventurebook.simulation;

import com.adventurebook.kafka.Topics;
import jakarta.annotation.PreDestroy;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.MemberDescription;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/** Asks Kafka which backends process the games now, and which partitions each one has. */
@Component
@OnlyInSimulation
class WorkingBackends {

    /**
     * @param number     counts from 1. It stays the same while the backend runs, and is then free again
     * @param partitions of the commands, and so of the games. Empty while the backend gets ready
     */
    record Backend(int number, Set<Integer> partitions) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(WorkingBackends.class);
    private static final long INTERVAL_SECONDS = 2;

    private final String group;
    private final Admin admin;
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    /** The number of each backend that runs, by the name of its consumer. */
    private Map<String, Integer> numbers = Map.of();
    private volatile List<Backend> now = List.of();

    WorkingBackends(@Value("${spring.kafka.streams.application-id}") String group, KafkaAdmin kafkaAdmin) {
        this.group = group;
        this.admin = Admin.create(kafkaAdmin.getConfigurationProperties());
        clock.scheduleWithFixedDelay(this::ask, 0, INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    /** In the order of their numbers. */
    List<Backend> now() {
        return now;
    }

    private void ask() {
        try {
            now = number(admin.describeConsumerGroups(List.of(group)).describedGroups().get(group)
                    .get(INTERVAL_SECONDS, TimeUnit.SECONDS).members());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // Keeps the last answer. An exception that leaves this method would end the schedule.
            LOG.debug("Kafka did not say which backends work", e);
        }
    }

    /** Every backend has one consumer for the commands, because each runs one stream thread. */
    List<Backend> number(Collection<MemberDescription> members) {
        Map<String, Integer> next = new HashMap<>(numbers);
        next.keySet().retainAll(members.stream().map(MemberDescription::clientId).toList());

        List<Backend> backends = new ArrayList<>();
        for (MemberDescription member : members) {
            if (!next.containsKey(member.clientId())) {
                next.put(member.clientId(), lowestFree(next.values()));
            }
            Set<Integer> partitions = member.assignment().topicPartitions().stream()
                    .filter(partition -> partition.topic().equals(Topics.GAME_COMMANDS))
                    .map(TopicPartition::partition)
                    .collect(Collectors.toSet());
            backends.add(new Backend(next.get(member.clientId()), partitions));
        }
        numbers = next;
        backends.sort(Comparator.comparing(Backend::number));
        return backends;
    }

    private static int lowestFree(Collection<Integer> taken) {
        int number = 1;
        while (taken.contains(number)) {
            number++;
        }
        return number;
    }

    @PreDestroy
    void close() {
        clock.shutdownNow();
        admin.close(Duration.ofSeconds(INTERVAL_SECONDS));
    }
}
