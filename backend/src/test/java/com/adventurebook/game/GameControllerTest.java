package com.adventurebook.game;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class GameControllerTest {

    private static final String COMMAND_ID = "3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11";

    /** Applies the rules at once, without Kafka. */
    private final GameCommands direct =
            command -> new GameCommandHandler(TestBooks.CATALOG).handle(null, command).reply();

    @Test
    void showsTheFirstSectionWithoutTheConsequences() {
        var response = post(direct, body(COMMAND_ID, "good"));

        assertThat(response).hasStatus(HttpStatus.CREATED).bodyJson().isStrictlyEqualTo("""
                {
                  "id": "3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11", "bookId": "good", "bookTitle": "Good",
                  "health": 10, "moveNumber": 0, "status": "IN_PROGRESS",
                  "text": "Start", "options": ["Jump", "Walk"]
                }
                """);
    }

    @Test
    void answers404ForABookThatDoesNotExist() {
        assertThat(post(direct, body(COMMAND_ID, "missing"))).hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.reason").isEqualTo("UNKNOWN_BOOK");
    }

    @Test
    void answers409WithTheProblemsOfABookThatIsNotPlayable() {
        assertThat(post(direct, body(COMMAND_ID, "broken"))).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.problems[0]").isEqualTo("The file is empty");
    }

    @Test
    void answers503WhenNoReplyCame() {
        GameCommands silent = command -> {
            throw new NoReplyException(command, new TimeoutException());
        };

        assertThat(post(silent, body(COMMAND_ID, "good"))).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void answers400WhenTheRequestIsIncompleteOrTheIdIsNotAUuid() {
        assertThat(post(direct, "{ \"bookId\": \"good\" }")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(direct, body("not-a-uuid", "good"))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private static MvcTestResult post(GameCommands commands, String body) {
        return MockMvcTester.of(new GameController(commands, TestBooks.CATALOG))
                .post().uri("/api/games").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static String body(String commandId, String bookId) {
        return "{ \"commandId\": \"%s\", \"bookId\": \"%s\" }".formatted(commandId, bookId);
    }
}
