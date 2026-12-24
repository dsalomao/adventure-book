package com.adventurebook.player;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerControllerTest {

    private static final String PASSWORD = "gull rock at night";

    private final Map<String, Account> stored = new HashMap<>();
    private final TestLogins logins = new TestLogins();
    /** What the browser holds, or null before the first login. */
    private Cookie cookie;

    private final Accounts accounts = new Accounts() {
        @Override
        public boolean create(Account account) {
            return stored.putIfAbsent(Account.keyOf(account.name()), account) == null;
        }

        @Override
        public Optional<Account> findByName(String name) {
            return Optional.ofNullable(stored.get(Account.keyOf(name)));
        }
    };

    /** The lowest strength, because the tests do not need slow hashes. */
    private final MockMvcTester mvc =
            tester(new PlayerController(accounts, logins, new BCryptPasswordEncoder(4)));

    @Test
    void createsAnAccountAndLogsThePlayerIn() {
        assertThat(post("/api/players", "Ines", PASSWORD)).hasStatus(HttpStatus.CREATED)
                .bodyJson().isStrictlyEqualTo("{ \"name\": \"Ines\" }");

        assertThat(loggedIn()).isEqualTo(new Player(stored.get("ines").playerId(), "Ines"));
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(mvc.get().uri("/api/player").cookie(cookie)).hasStatusOk()
                .bodyJson().isStrictlyEqualTo("{ \"name\": \"Ines\" }");
    }

    @Test
    void storesOnlyAHashOfThePassword() {
        post("/api/players", "Ines", PASSWORD);

        assertThat(stored.get("ines").toString()).doesNotContain(PASSWORD).contains("$2");
    }

    @Test
    void refusesANameThatIsTakenInAnyCase() {
        post("/api/players", "Ines", PASSWORD);
        cookie = null;

        assertThat(post("/api/players", "INES", "another password")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.reason").isEqualTo("NAME_TAKEN");
        assertThat(loggedIn()).isNull();
    }

    @Test
    void aRetryOfANewAccountLogsIn() {
        post("/api/players", "Ines", PASSWORD);
        Player first = loggedIn();

        assertThat(post("/api/players", "Ines", PASSWORD)).hasStatus(HttpStatus.CREATED);
        assertThat(loggedIn()).isEqualTo(first);
    }

    @Test
    void refusesANameOrPasswordThatIsNotAllowed() {
        for (String name : new String[]{"", "ab", "x".repeat(21), "In es", "<b>"}) {
            assertThat(post("/api/players", name, PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST);
        }
        for (String password : new String[]{"", "1234567", "x".repeat(73), "é".repeat(37)}) {
            assertThat(post("/api/players", "Ines", password)).hasStatus(HttpStatus.BAD_REQUEST);
        }
        assertThat(mvc.post().uri("/api/players").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(stored).isEmpty();
    }

    @Test
    void logsInAndOut() {
        post("/api/players", "Ines", PASSWORD);
        Player created = loggedIn();
        cookie = null;

        assertThat(post("/api/login", "ines", PASSWORD)).hasStatusOk();
        assertThat(loggedIn()).isEqualTo(created);

        assertThat(mvc.post().uri("/api/logout").cookie(cookie)).hasStatus(HttpStatus.NO_CONTENT)
                .cookies().hasMaxAge("login", Duration.ZERO);
        // The browser drops the cookie, and a copy of it is worth nothing either.
        assertThat(loggedIn()).isNull();
        assertThat(mvc.get().uri("/api/player").cookie(cookie)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(mvc.post().uri("/api/logout")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(mvc.get().uri("/api/player")).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void givesTheSameAnswerForAWrongNameAndAWrongPassword() throws Exception {
        post("/api/players", "Ines", PASSWORD);
        cookie = null;

        MvcTestResult wrongPassword = post("/api/login", "Ines", "another password");
        MvcTestResult wrongName = post("/api/login", "Tomas", PASSWORD);

        assertThat(wrongPassword).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(wrongName).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(wrongName.getResponse().getContentAsString())
                .isEqualTo(wrongPassword.getResponse().getContentAsString());
        assertThat(post("/api/login", "Ines", "x".repeat(200))).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(loggedIn()).isNull();
    }

    @Test
    void answers503AndNot401WhileTheAccountsCannotBeRead() {
        Accounts away = new Accounts() {
            @Override
            public boolean create(Account account) {
                throw new AccountsUnavailableException("Away", null);
            }

            @Override
            public Optional<Account> findByName(String name) {
                throw new AccountsUnavailableException("Away", null);
            }
        };
        var mvc = tester(new PlayerController(away, logins, new BCryptPasswordEncoder(4)));

        for (String path : new String[]{"/api/login", "/api/players"}) {
            assertThat(mvc.post().uri(path).contentType(MediaType.APPLICATION_JSON).content(body("Ines", PASSWORD)))
                    .hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private Player loggedIn() {
        return cookie == null ? null : logins.find(cookie.getValue()).orElse(null);
    }

    private MvcTestResult post(String path, String name, String password) {
        MvcTestResult result = mvc.post().uri(path)
                .contentType(MediaType.APPLICATION_JSON).content(body(name, password)).exchange();
        Cookie answered = result.getResponse().getCookie(PlayerController.LOGIN_COOKIE);
        if (answered != null) {
            cookie = answered;
        }
        return result;
    }

    private MockMvcTester tester(PlayerController controller) {
        return MockMvcTester.of(List.of(controller), builder -> logins.addTo(builder).build());
    }

    private static String body(String name, String password) {
        return "{ \"name\": \"%s\", \"password\": \"%s\" }".formatted(name, password);
    }
}
