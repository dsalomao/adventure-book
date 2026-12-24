package com.adventurebook.player;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Creates accounts and logs players in and out. The login is a secret in a cookie that
 * scripts cannot read and other sites cannot use.
 */
@RestController
@RequestMapping("/api")
class PlayerController {

    static final String LOGIN_COOKIE = "login";

    private static final Logger LOG = LoggerFactory.getLogger(PlayerController.class);

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{3,20}");
    private static final int MIN_PASSWORD_LENGTH = 8;
    /** BCrypt cannot hash more. */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final Accounts accounts;
    private final Logins logins;
    private final PasswordEncoder passwords;
    private final String hashOfNoPassword;

    PlayerController(Accounts accounts, Logins logins, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.logins = logins;
        this.passwords = passwords;
        this.hashOfNoPassword = passwords.encode(UUID.randomUUID().toString());
    }

    record Credentials(String name, String password) {
    }

    /** What the client may know about a player. */
    record PlayerView(String name) {
    }

    /** Creates an account and logs the player in. */
    @PostMapping("/players")
    ResponseEntity<?> create(@RequestBody Credentials credentials) {
        String name = credentials.name();
        String password = credentials.password();
        if (name == null || !NAME.matcher(name).matches()) {
            return problem(HttpStatus.BAD_REQUEST, "INVALID_NAME",
                    "A name has 3 to 20 letters, digits, dashes or underscores");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH || bytesOf(password) > MAX_PASSWORD_BYTES) {
            return problem(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD",
                    "A password has at least 8 characters and at most 72 bytes");
        }
        var account = new Account(UUID.randomUUID(), name, passwords.encode(password));
        if (accounts.create(account)) {
            return logIn(account, HttpStatus.CREATED);
        }
        // A retry after a lost answer finds the account that the first try created.
        Optional<Account> own = authenticate(name, password);
        if (own.isPresent()) {
            return logIn(own.get(), HttpStatus.CREATED);
        }
        return problem(HttpStatus.CONFLICT, "NAME_TAKEN", "This name is taken");
    }

    @PostMapping("/login")
    ResponseEntity<?> logIn(@RequestBody Credentials credentials) {
        if (credentials.name() == null || credentials.password() == null) {
            return problem(HttpStatus.BAD_REQUEST, "INCOMPLETE", "name and password are required");
        }
        Optional<Account> account = authenticate(credentials.name(), credentials.password());
        if (account.isEmpty()) {
            return problem(HttpStatus.UNAUTHORIZED, "WRONG_CREDENTIALS", "The name or the password is wrong");
        }
        return logIn(account.get(), HttpStatus.OK);
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logOut(@CookieValue(name = LOGIN_COOKIE, required = false) String secret) {
        if (secret != null) {
            logins.close(secret);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("").maxAge(0).build().toString())
                .build();
    }

    /** Tells the client who is logged in. A guest gets an empty answer. */
    @GetMapping("/player")
    ResponseEntity<PlayerView> player(Player player) {
        return player == null
                ? ResponseEntity.noContent().build()
                : ResponseEntity.ok(new PlayerView(player.name()));
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> unavailable(AccountsUnavailableException e) {
        LOG.warn(e.getMessage(), e.getCause());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "UNAVAILABLE", "The accounts did not answer. Try again.");
    }

    private Optional<Account> authenticate(String name, String password) {
        Optional<Account> account = accounts.findByName(name);
        // Also hashes for an unknown name, so that the time taken does not tell which names exist.
        String hash = account.map(Account::passwordHash).orElse(hashOfNoPassword);
        boolean matches = bytesOf(password) <= MAX_PASSWORD_BYTES && passwords.matches(password, hash);
        return account.filter(found -> matches);
    }

    /** Each login gets a new secret, so one that someone else planted before is worth nothing after it. */
    private ResponseEntity<PlayerView> logIn(Account account, HttpStatus status) {
        String secret = logins.open(new Player(account.playerId(), account.name()));
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookie(secret).build().toString())
                .body(new PlayerView(account.name()));
    }

    /** Without a maximum age, the browser forgets it when it is closed. */
    private static ResponseCookie.ResponseCookieBuilder cookie(String secret) {
        return ResponseCookie.from(LOGIN_COOKIE, secret).path("/").httpOnly(true).sameSite("Strict");
    }

    private static int bytesOf(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length;
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String reason, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("reason", reason);
        return ResponseEntity.of(problem).build();
    }
}
