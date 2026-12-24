package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;
import com.adventurebook.domain.MoveResult.MoveMade;
import com.adventurebook.game.GameController.ConsequenceView;
import com.adventurebook.game.GameReply.Accepted;
import com.adventurebook.player.Player;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class GameControllerTest {

    private static final String COMMAND_ID = "3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11";

    private static final Player PLAYER = new Player(UUID.randomUUID(), "ines");
    private static final Player STRANGER = new Player(UUID.randomUUID(), "tomas");
    private static final GameQueries NO_GAMES = queries(Map.of());

    private final Map<String, StoredGame> games = new HashMap<>();
    private final GameQueries stored = queries(games);

    /** Applies the rules at once, without Kafka. */
    private final GameCommands direct = command -> {
        var decision = new GameCommandHandler(TestBooks.CATALOG).handle(games.get(command.gameId()), command);
        if (decision.stored() != null) {
            games.put(command.gameId(), decision.stored());
        }
        return decision.reply();
    };

    @Test
    void showsTheFirstSectionWithoutTheConsequences() {
        var response = post(direct, body(COMMAND_ID, "good"));

        assertThat(response).hasStatus(HttpStatus.CREATED).bodyJson().isStrictlyEqualTo("""
                {
                  "id": "3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11", "guest": true, "bookId": "good", "bookTitle": "Good",
                  "health": 10, "maxHealth": 10, "moveNumber": 0, "status": "IN_PROGRESS",
                  "consequence": null,
                  "text": "Start", "options": ["Jump", "Walk", "Fall"]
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

    @Test
    void showsTheNextSectionAfterAChoice() {
        post(direct, body(COMMAND_ID, "good"));

        assertThat(choose(COMMAND_ID, 0, 1)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {
                  "id": "3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11", "guest": true, "bookId": "good", "bookTitle": "Good",
                  "health": 10, "maxHealth": 10, "moveNumber": 1, "status": "WON",
                  "consequence": null, "text": "Done", "options": []
                }
                """);
    }

    @Test
    void showsWhatTheChoiceDidToThePlayer() {
        post(direct, body(COMMAND_ID, "good"));

        var response = choose(COMMAND_ID, 0, 0);

        assertThat(response).hasStatusOk().bodyJson().extractingPath("$.health").isEqualTo(7);
        assertThat(response).bodyJson().extractingPath("$.consequence")
                .isEqualTo(Map.of("text", "Ouch", "healthChange", -3));
    }

    @Test
    void showsTheHealthThatChangedAndNotTheValueInTheBook() {
        assertThat(ConsequenceView.of(move(4, 0, "Crash"))).isEqualTo(new ConsequenceView("Crash", -4));
        assertThat(ConsequenceView.of(move(10, 10, "Soup"))).isEqualTo(new ConsequenceView("Soup", 0));
    }

    @Test
    void showsAConsequenceThatTheBookDoesNotDescribe() {
        assertThat(ConsequenceView.of(move(10, 7, null))).isEqualTo(new ConsequenceView(null, -3));
    }

    @Test
    void tellsAPlayerWhoDiedWhyAndOffersNoOptions() {
        post(direct, body(COMMAND_ID, "good"));

        var response = choose(COMMAND_ID, 0, 2);

        assertThat(response).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("LOST");
        assertThat(response).bodyJson().extractingPath("$.consequence.text").isEqualTo("Crash");
        assertThat(response).bodyJson().extractingPath("$.options").asArray().isEmpty();
    }

    @Test
    void refusesAChoiceThatDoesNotFitTheGame() {
        assertThat(choose(COMMAND_ID, 0, 0)).hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.reason").isEqualTo("UNKNOWN_GAME");
        post(direct, body(COMMAND_ID, "good"));

        assertThat(choose(COMMAND_ID, 1, 0)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.reason").isEqualTo("WRONG_MOVE_NUMBER");
        assertThat(choose(COMMAND_ID, 0, 9)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.reason").isEqualTo("UNKNOWN_OPTION");
        choose(COMMAND_ID, 0, 1);
        assertThat(choose(COMMAND_ID, 1, 0)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.reason").isEqualTo("GAME_OVER");
    }

    @Test
    void answers400WhenAChoiceIsIncompleteOrTheGameIdIsNotAUuid() {
        for (String field : new String[]{"commandId", "moveNumber", "optionIndex"}) {
            String incomplete = choiceBody(0, 0).replace(field, "other");
            assertThat(post(direct, "/api/games/" + COMMAND_ID + "/choices", incomplete))
                    .hasStatus(HttpStatus.BAD_REQUEST);
        }
        assertThat(choose("not-a-uuid", 0, 0)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void showsASavedGameTheWayItsLastChoiceDid() throws Exception {
        post(direct, body(COMMAND_ID, "good"));
        assertThat(get(COMMAND_ID)).hasStatusOk().bodyJson().extractingPath("$.text").isEqualTo("Start");
        String afterChoice = choose(COMMAND_ID, 0, 0).getResponse().getContentAsString();

        assertThat(afterChoice).contains("Ouch");
        assertThat(get(COMMAND_ID)).hasStatusOk().bodyJson().isStrictlyEqualTo(afterChoice);
    }

    @Test
    void answers404ForAGameThatDoesNotExist() {
        assertThat(get(COMMAND_ID)).hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.reason").isEqualTo("UNKNOWN_GAME");
    }

    @Test
    void refusesASavedGameWhenItsBookIsGoneOrNoLongerPlayable() {
        games.put(COMMAND_ID, gameOf("missing"));
        assertThat(get(COMMAND_ID)).hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().extractingPath("$.reason").isEqualTo("UNKNOWN_BOOK");

        games.put(COMMAND_ID, gameOf("broken"));
        assertThat(get(COMMAND_ID)).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.reason").isEqualTo("BOOK_NOT_PLAYABLE");
    }

    @Test
    void answers503AndNot404WhileTheGamesCannotBeRead() {
        GameQueries unavailable = new GameQueries() {
            @Override
            public Optional<StoredGame> findById(String gameId) {
                throw new GamesUnavailableException("Loading", null);
            }

            @Override
            public PlayerGames findByPlayer(UUID playerId) {
                throw new GamesUnavailableException("Loading", null);
            }
        };

        assertThat(get(unavailable, "/api/games", PLAYER)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(get(unavailable, "/api/games/" + COMMAND_ID, null)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void showsAPlayersGameOnlyToThatPlayer() {
        post(direct, "/api/games", body(COMMAND_ID, "good"), PLAYER);
        String path = "/api/games/" + COMMAND_ID;

        assertThat(get(stored, path, PLAYER)).hasStatusOk().bodyJson().extractingPath("$.guest").isEqualTo(false);
        for (Player other : new Player[]{STRANGER, null}) {
            assertThat(get(stored, path, other)).hasStatus(HttpStatus.FORBIDDEN)
                    .bodyJson().extractingPath("$.reason").isEqualTo("NOT_YOUR_GAME");
            assertThat(post(direct, path + "/choices", choiceBody(0, 0), other)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(post(direct, path + "/choices", choiceBody(0, 0), PLAYER)).hasStatusOk();
    }

    @Test
    void listsTheGamesOfThePlayerWhoIsLoggedIn() {
        post(direct, "/api/games", body(COMMAND_ID, "good"), PLAYER);

        assertThat(get(stored, "/api/games", PLAYER)).hasStatusOk()
                .bodyJson().isStrictlyEqualTo("{ \"good\": \"" + COMMAND_ID + "\" }");
        assertThat(get(stored, "/api/games", STRANGER)).hasStatusOk().bodyJson().isStrictlyEqualTo("{}");
        assertThat(get(stored, "/api/games", null)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void savesAGuestsGameForThePlayerWhoIsLoggedIn() {
        post(direct, body(COMMAND_ID, "good"));
        String path = "/api/games/" + COMMAND_ID + "/save";
        String body = "{ \"commandId\": \"" + UUID.randomUUID() + "\" }";

        assertThat(post(direct, path, body, null)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(post(direct, path, "{}", PLAYER)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(direct, path, body, PLAYER)).hasStatusOk()
                .bodyJson().extractingPath("$.guest").isEqualTo(false);
        assertThat(post(direct, path, body, STRANGER)).hasStatus(HttpStatus.FORBIDDEN);
    }

    private static StoredGame gameOf(String bookId) {
        var game = new GameSession(COMMAND_ID, bookId, 7, 10, 0, GameStatus.IN_PROGRESS);
        return new StoredGame(game, UUID.fromString(COMMAND_ID), new Accepted(game, null, null));
    }

    private MvcTestResult get(String gameId) {
        return get(stored, "/api/games/" + gameId, null);
    }

    private static MvcTestResult get(GameQueries queries, String path, Player player) {
        GameCommands none = command -> {
            throw new AssertionError("Reading a game must not send a command");
        };
        return MockMvcTester.of(new GameController(none, queries, TestBooks.CATALOG))
                .get().uri(path).session(session(player)).exchange();
    }

    private static MoveMade move(int healthBefore, int healthAfter, String consequenceText) {
        return new MoveMade(COMMAND_ID, 1, 0, 7, 8, healthBefore, healthAfter, consequenceText, GameStatus.IN_PROGRESS);
    }

    private MvcTestResult choose(String gameId, int moveNumber, int optionIndex) {
        return post(direct, "/api/games/" + gameId + "/choices", choiceBody(moveNumber, optionIndex));
    }

    private static String choiceBody(int moveNumber, int optionIndex) {
        return "{ \"commandId\": \"%s\", \"moveNumber\": %d, \"optionIndex\": %d }"
                .formatted(UUID.randomUUID(), moveNumber, optionIndex);
    }

    private static MvcTestResult post(GameCommands commands, String body) {
        return post(commands, "/api/games", body);
    }

    private static MvcTestResult post(GameCommands commands, String path, String body) {
        return post(commands, path, body, null);
    }

    private static MvcTestResult post(GameCommands commands, String path, String body, Player player) {
        return MockMvcTester.of(new GameController(commands, NO_GAMES, TestBooks.CATALOG))
                .post().uri(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .session(session(player)).exchange();
    }

    /** Setting null leaves the session of a guest empty. */
    private static MockHttpSession session(Player player) {
        var session = new MockHttpSession();
        session.setAttribute(Player.SESSION_ATTRIBUTE, player);
        return session;
    }

    private static GameQueries queries(Map<String, StoredGame> games) {
        return new GameQueries() {
            @Override
            public Optional<StoredGame> findById(String gameId) {
                return Optional.ofNullable(games.get(gameId));
            }

            @Override
            public PlayerGames findByPlayer(UUID playerId) {
                return new PlayerGames(games.values().stream()
                        .filter(game -> playerId.equals(game.playerId()))
                        .collect(Collectors.toMap(game -> game.game().bookId(), game -> game.game().id())));
            }
        };
    }

    private static String body(String commandId, String bookId) {
        return "{ \"commandId\": \"%s\", \"bookId\": \"%s\" }".formatted(commandId, bookId);
    }
}
