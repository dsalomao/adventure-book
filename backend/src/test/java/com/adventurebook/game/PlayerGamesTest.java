package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;
import com.adventurebook.game.PlayerGames.Update;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerGamesTest {

    private static final PlayerGames FIRST = PlayerGames.NONE.after(played("first", 1));

    @Test
    void keepsOneGameForEachBook() {
        var other = new GameSession("other", "caverns", 1, 10, 0, GameStatus.IN_PROGRESS);

        assertThat(FIRST.after(new Update(other, false)).gameIds())
                .isEqualTo(Map.of("lamp", "first", "caverns", "other"));
    }

    @Test
    void aNewGameReplacesAnEarlierOneOnlyAtItsFirstChoice() {
        PlayerGames started = FIRST.after(played("second", 0));

        assertThat(started.gameIds()).isEqualTo(Map.of("lamp", "first"));
        assertThat(started.after(played("second", 1)).gameIds()).isEqualTo(Map.of("lamp", "second"));
    }

    @Test
    void aNewGameReplacesAnEarlierOneWhenThePlayerSavesIt() {
        var second = new GameSession("second", "lamp", 1, 10, 0, GameStatus.IN_PROGRESS);

        assertThat(FIRST.after(new Update(second, true)).gameIds()).isEqualTo(Map.of("lamp", "second"));
    }

    @Test
    void forgetsAGameThatIsOverAndNoOther() {
        assertThat(FIRST.after(over("first")).gameIds()).isEmpty();
        assertThat(FIRST.after(over("second")).gameIds()).isEqualTo(Map.of("lamp", "first"));
    }

    private static Update played(String gameId, int moveNumber) {
        return new Update(new GameSession(gameId, "lamp", 1, 10, moveNumber, GameStatus.IN_PROGRESS), false);
    }

    private static Update over(String gameId) {
        return new Update(new GameSession(gameId, "lamp", 1, 0, 2, GameStatus.LOST), false);
    }
}
