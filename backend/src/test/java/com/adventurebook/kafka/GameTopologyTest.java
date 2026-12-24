package com.adventurebook.kafka;

import com.adventurebook.game.GameCommandHandler;
import com.adventurebook.game.PlayerGames;
import com.adventurebook.game.StoredGame;
import com.adventurebook.game.TestBooks;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.apache.kafka.streams.test.TestRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks what is written to Kafka, as text, because stored messages must stay readable. */
class GameTopologyTest {

    private static final String ID = "3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11";
    private static final String START = """
            {"type":"StartGame","commandId":"%s","bookId":"good"}""".formatted(ID);
    private static final String GAME = """
            {"id":"%s","bookId":"good","sectionId":7,"health":10,"moveNumber":0,"status":"IN_PROGRESS"}"""
            .formatted(ID);

    @TempDir
    Path stateDir;

    private TopologyTestDriver driver;
    private TestInputTopic<String, String> commands;
    private TestOutputTopic<String, String> events;
    private TestOutputTopic<String, String> replies;

    @BeforeEach
    void startTopology() {
        var builder = new StreamsBuilder();
        GameTopology.build(builder, new GameCommandHandler(TestBooks.CATALOG));
        var config = new Properties();
        config.put(StreamsConfig.STATE_DIR_CONFIG, stateDir.toString());
        driver = new TopologyTestDriver(builder.build(), config);
        commands = driver.createInputTopic(Topics.GAME_COMMANDS, new StringSerializer(), new StringSerializer());
        events = driver.createOutputTopic(Topics.GAME_EVENTS, new StringDeserializer(), new StringDeserializer());
        replies = driver.createOutputTopic(Topics.GAME_REPLIES, new StringDeserializer(), new StringDeserializer());
    }

    @AfterEach
    void closeTopology() {
        driver.close();
    }

    @Test
    void anAcceptedCommandGivesOneEventAndOneReply() {
        commands.pipeInput(ID, START);

        var event = events.readKeyValue();
        assertThat(event.key).isEqualTo(ID);
        assertThat(event.value)
                .contains("\"commandId\":\"" + ID + "\"", "\"schemaVersion\":2", "\"playerId\":null")
                .contains("\"change\":{\"type\":\"GameStarted\",\"game\":" + GAME + "}");
        var reply = replies.readKeyValue();
        assertThat(reply.key).isEqualTo(ID);
        assertThat(reply.value).isEqualTo("{\"type\":\"Accepted\",\"game\":" + GAME + ",\"move\":null,\"playerId\":null}");
        assertThat(events.isEmpty()).isTrue();
        assertThat(replies.isEmpty()).isTrue();
    }

    @Test
    void theSameCommandTwiceGivesOneEventAndTheSameReply() {
        commands.pipeInput(ID, START);
        commands.pipeInput(ID, START);

        assertThat(events.readValuesToList()).hasSize(1);
        var answers = replies.readValuesToList();
        assertThat(answers).hasSize(2);
        assertThat(answers.get(1)).isEqualTo(answers.get(0));
    }

    @Test
    void aChoiceIsStoredAsOneEventAlsoWhenItIsSentTwice() {
        String choice = """
                {"type":"ChooseOption","commandId":"8f8f3f3c-31b0-4f0e-9d0c-5b0c8d2f9a77","gameId":"%s",\
                "optionIndex":0,"moveNumber":0}""".formatted(ID);
        commands.pipeInput(ID, START);
        commands.pipeInput(ID, choice);
        commands.pipeInput(ID, choice);

        assertThat(events.readValuesToList()).hasSize(2).last().asString()
                .contains("\"commandId\":\"8f8f3f3c-31b0-4f0e-9d0c-5b0c8d2f9a77\"")
                .contains("""
                        "change":{"type":"OptionChosen","move":{"gameId":"%s","moveNumber":1,"optionIndex":0,\
                        "fromSectionId":7,"toSectionId":8,"healthBefore":10,"healthAfter":7,\
                        "consequenceText":"Ouch","status":"WON"}}""".formatted(ID));
        var answers = replies.readValuesToList();
        assertThat(answers).hasSize(3);
        assertThat(answers.get(1)).contains("\"health\":7", "\"consequenceText\":\"Ouch\"");
        assertThat(answers.get(2)).isEqualTo(answers.get(1));
    }

    @Test
    void aRefusedCommandGivesAReplyButNoEvent() {
        commands.pipeInput(ID, START.replace("good", "missing"));

        assertThat(replies.readValue())
                .isEqualTo("{\"type\":\"Rejected\",\"reason\":\"UNKNOWN_BOOK\",\"problems\":[]}");
        assertThat(events.isEmpty()).isTrue();
        assertThat(driver.getKeyValueStore(GameTopology.GAMES_STORE).get(ID)).isNull();
    }

    @Test
    void theEventsAndTheListOfGamesKnowThePlayer() {
        String player = "0b9d5b0e-3f0e-4b57-8a53-5f3f1f0a9c11";
        commands.pipeInput(ID, START.replace("}", ",\"playerId\":\"" + player + "\"}"));

        assertThat(events.readValue()).contains("\"playerId\":\"" + player + "\"");
        assertThat(playerGames(player)).isEqualTo(new PlayerGames(Map.of("good", ID)));

        commands.pipeInput(ID, """
                {"type":"ChooseOption","commandId":"8f8f3f3c-31b0-4f0e-9d0c-5b0c8d2f9a77","gameId":"%s",\
                "playerId":"%s","optionIndex":0,"moveNumber":0}""".formatted(ID, player));

        assertThat(playerGames(player)).as("the game is over").isEqualTo(PlayerGames.NONE);
    }

    @Test
    void savingAGuestsGameIsAnEventAndPutsItInTheListOfThePlayer() {
        String player = "0b9d5b0e-3f0e-4b57-8a53-5f3f1f0a9c11";
        commands.pipeInput(ID, START);
        assertThat(playerGames(player)).isNull();

        commands.pipeInput(ID, """
                {"type":"SaveGame","commandId":"8f8f3f3c-31b0-4f0e-9d0c-5b0c8d2f9a77","gameId":"%s",\
                "playerId":"%s"}""".formatted(ID, player));

        assertThat(events.readValuesToList()).hasSize(2).last().asString()
                .contains("\"change\":{\"type\":\"GameSaved\",\"moveNumber\":0}");
        assertThat(playerGames(player)).isEqualTo(new PlayerGames(Map.of("good", ID)));
    }

    /** Written before there were players, and still in the backup of the store. */
    @Test
    void aGameStoredWithoutAPlayerIsAGuestsGame() {
        String old = """
                {"game":%1$s,"lastCommandId":"%2$s","lastReply":{"type":"Accepted","game":%1$s,"move":null}}"""
                .formatted(GAME, ID);

        StoredGame game = JsonSerdes.of(StoredGame.class).deserializer()
                .deserialize("games", old.getBytes(StandardCharsets.UTF_8));

        assertThat(game.playerId()).isNull();
        assertThat(game.game().health()).isEqualTo(10);
    }

    private Object playerGames(String playerId) {
        return driver.getKeyValueStore(GameTopology.PLAYER_GAMES_STORE).get(playerId);
    }

    @Test
    void theReplyKeepsTheHeadersOfItsCommand() {
        var headers = new RecordHeaders().add("kafka_correlationId", new byte[]{1, 2});

        commands.pipeInput(new TestRecord<>(ID, START, headers));

        assertThat(replies.readRecord().headers().lastHeader("kafka_correlationId").value())
                .containsExactly(1, 2);
    }
}
