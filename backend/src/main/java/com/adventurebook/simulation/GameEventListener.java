package com.adventurebook.simulation;

import com.adventurebook.domain.GameStatus;
import com.adventurebook.game.GameEvent;
import com.adventurebook.game.GameEvent.GameSaved;
import com.adventurebook.game.GameEvent.GameStarted;
import com.adventurebook.game.GameEvent.OptionChosen;
import com.adventurebook.kafka.Topics;
import com.adventurebook.simulation.Measurements.Happening;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * Follows the event log like any other reader of it, apart from the backend that writes it. So the
 * page shows what really arrived in Kafka, and not what the producers meant to send.
 */
@Component
@OnlyInSimulation
class GameEventListener {

    private final JsonMapper json;
    private final Measurements measurements;

    GameEventListener(JsonMapper json, Measurements measurements) {
        this.json = json;
        this.measurements = measurements;
    }

    /** A new group each time, so that it starts with the events from now on. */
    @KafkaListener(topics = Topics.GAME_EVENTS, batch = "true",
            groupId = "simulation-#{T(java.util.UUID).randomUUID()}",
            properties = {"auto.offset.reset=latest", "isolation.level=read_committed"})
    void on(List<ConsumerRecord<String, String>> events) {
        for (ConsumerRecord<String, String> event : events) {
            on(json.readValue(event.value(), GameEvent.class), event.partition());
        }
    }

    private void on(GameEvent event, int partition) {
        String what = switch (event.change()) {
            case GameStarted started -> "started a game";
            case GameSaved saved -> "saved a game";
            case OptionChosen chosen -> switch (chosen.move().status()) {
                case IN_PROGRESS -> "made a choice";
                case WON -> "won";
                case LOST -> "died";
            };
        };
        boolean finished = event.change() instanceof OptionChosen chosen
                && chosen.move().status() != GameStatus.IN_PROGRESS;
        measurements.happened(new Happening(SimulatedUser.nameOf(event.playerId()), what), finished, partition);
    }
}
