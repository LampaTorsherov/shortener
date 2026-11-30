package com.github.romanqed.shortener;

import com.github.romanqed.shortener.core.model.Link;
import com.github.romanqed.shortener.core.model.User;
import com.github.romanqed.shortener.core.service.StoredLinkService;
import com.github.romanqed.shortener.core.service.StoredLinkService.LinkServiceConfig;
import com.github.romanqed.shortener.core.service.StoredUserService;
import com.github.romanqed.shortener.ui.ConsoleApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class ConsoleApplicationTest {
    private final TestSupport.MemoryStore<User> users = new TestSupport.MemoryStore<>();
    private final TestSupport.MemoryStore<Link> links = new TestSupport.MemoryStore<>();
    private final TestSupport.Events events = new TestSupport.Events();
    private final List<URI> opened = new ArrayList<>();
    private ConsoleApplication console;

    @BeforeEach
    void setUp() {
        var clock = new TestSupport.MutableClock();
        var sequence = new AtomicInteger();
        var userService = new StoredUserService(clock, this.users);
        var linkService = new StoredLinkService(clock, this.links, this.events,
                length -> String.format(Locale.ROOT, "%0" + length + "d", sequence.incrementAndGet()),
                new LinkServiceConfig(60, 8));
        this.console = new ConsoleApplication(userService, linkService, this.opened::add, 3);
    }

    private String run(String commands) {
        var bytes = new ByteArrayOutputStream();
        try (var scanner = new Scanner(commands);
             var out = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            this.console.run(scanner, out);
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void createsUserAndLinkFollowsDirectInputAndBlocksExhaustedLink() {
        var output = run("""
                create https://example.com 2
                open 00000001
                short://00000001
                open 00000001
                info 00000001
                exit
                """);

        var link = this.links.get("00000001");
        assertNotNull(link);
        assertNotNull(this.users.get(link.owner().toString()));
        assertEquals(2, link.visits());
        assertEquals(2, this.opened.size());
        assertTrue(this.opened.stream().allMatch(URI.create("https://example.com")::equals));
        assertEquals(List.of(link.id()), this.events.exhausted);
        assertTrue(output.contains("2/2"), output);
        assertTrue(output.contains("Error:"), output);
    }

    @Test
    void supportsDefaultLimitAndMultipleUsersAndPublicFollow() {
        run("""
                create https://example.com
                logout
                create https://example.com 5
                open 00000001
                exit
                """);
        var first = this.links.get("00000001");
        var second = this.links.get("00000002");
        assertNotNull(first);
        assertNotNull(second);
        assertEquals(3, first.limit());
        assertEquals(5, second.limit());
        assertNotEquals(first.owner(), second.owner());
        assertEquals(1, first.visits());
        assertEquals(2, TestSupport.collect(this.users.list()).size());
    }

    @Test
    void invalidInputDoesNotTerminateSession() {
        var output = run("""
                help
                user invalid-uuid
                create
                create https://example.com invalid-limit
                open missing
                create https://example.com 1
                exit
                """);
        assertTrue(output.contains("create <url>"), output);
        assertTrue(output.contains("Error:"), output);
        assertNotNull(this.links.get("00000001"));
        assertTrue(output.contains("Goodbye"), output);
    }

    @Test
    void successfulLoginSwitchesUserAndPrintsRegistrationDate() {
        var firstId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var secondId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        var first = new User(firstId, TestSupport.START.plusSeconds(12345));
        var second = new User(secondId, TestSupport.START.plusSeconds(98765));
        this.users.put(first);
        this.users.put(second);

        var output = run("""
                user %s
                user %s
                create https://example.com
                whoami
                exit
                """.formatted(firstId, secondId));

        var format = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss", Locale.ROOT)
                .withZone(ZoneId.systemDefault());
        var firstLogin = "Current user: " + firstId + System.lineSeparator()
                + "Registered: " + format.format(first.createdAt());
        var secondLogin = "Current user: " + secondId + System.lineSeparator()
                + "Registered: " + format.format(second.createdAt());
        var firstPosition = output.indexOf(firstLogin);
        var secondPosition = output.indexOf(secondLogin);
        assertTrue(firstPosition >= 0, output);
        assertTrue(secondPosition > firstPosition, output);
        assertTrue(output.substring(secondPosition + secondLogin.length())
                .contains("Current user: " + secondId), output);
        assertFalse(output.contains("Error:"), output);
        var link = this.links.get("00000001");
        assertNotNull(link);
        assertEquals(secondId, link.owner());
        assertEquals(2, TestSupport.collect(this.users.list()).size());
    }

    @Test
    void failedLoginPreservesCurrentUser() {
        var id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        this.users.put(new User(id, TestSupport.START));
        var output = run("""
                user %s
                create https://example.com
                user 00000000-0000-0000-0000-000000000000
                whoami
                limit 00000001 7
                exit
                """.formatted(id));

        var error = output.indexOf("Error: Invalid user id");
        assertTrue(error >= 0, output);
        var afterError = output.substring(error);
        assertTrue(afterError.contains("Current user: " + id), output);
        assertTrue(afterError.contains("Link limit updated"), output);
        assertTrue(afterError.contains("Goodbye"), output);
        var link = this.links.get("00000001");
        assertNotNull(link);
        assertEquals(id, link.owner());
        assertEquals(7, link.limit());
        assertEquals(1, TestSupport.collect(this.users.list()).size());
    }

    @Test
    void failedLoginWithoutSessionDoesNotRegisterUser() {
        var output = run("""
                user 00000000-0000-0000-0000-000000000000
                whoami
                exit
                """);

        var error = output.indexOf("Error: Invalid user id");
        assertTrue(error >= 0, output);
        var afterError = output.substring(error);
        assertTrue(afterError.contains("No user selected"), output);
        assertTrue(afterError.contains("Goodbye"), output);
        assertFalse(output.contains("Registered:"), output);
        assertTrue(TestSupport.collect(this.users.list()).isEmpty());
    }
}
