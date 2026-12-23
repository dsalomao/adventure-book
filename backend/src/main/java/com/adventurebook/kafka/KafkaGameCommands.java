package com.adventurebook.kafka;

import com.adventurebook.game.GameCommand;
import com.adventurebook.game.GameCommands;
import com.adventurebook.game.GameReply;
import com.adventurebook.game.NoReplyException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.requestreply.ReplyingKafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;

/** Writes a command to Kafka and waits for the reply that carries the same correlation id. */
@Component
class KafkaGameCommands implements GameCommands {

    private final ReplyingKafkaTemplate<String, GameCommand, GameReply> kafka;

    KafkaGameCommands(ReplyingKafkaTemplate<String, GameCommand, GameReply> kafka) {
        this.kafka = kafka;
    }

    @Override
    public GameReply send(GameCommand command) {
        try {
            // The future fails by itself when the reply timeout of the template has passed.
            return kafka.sendAndReceive(new ProducerRecord<>(Topics.GAME_COMMANDS, command.gameId(), command))
                    .get()
                    .value();
        } catch (ExecutionException | KafkaException e) {
            throw new NoReplyException(command, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NoReplyException(command, e);
        }
    }
}
