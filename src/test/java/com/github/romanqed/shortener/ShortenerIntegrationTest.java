package com.github.romanqed.shortener;

import com.github.romanqed.shortener.core.model.Link;
import com.github.romanqed.shortener.core.model.User;
import com.github.romanqed.shortener.core.service.StoredLinkService;
import com.github.romanqed.shortener.core.service.StoredLinkService.LinkServiceConfig;
import com.github.romanqed.shortener.core.service.StoredUserService;
import com.github.romanqed.shortener.infra.FileStore;
import com.github.romanqed.shortener.infra.GsonFileStoreDriver;
import com.github.romanqed.shortener.infra.RandomCodeGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class ShortenerIntegrationTest {
    @TempDir
    Path temp;

    @Test
    void persistsLifecycleAndPurgesExpiredLinkWithoutDeletingOwner() {
        var clock = new TestSupport.MutableClock();
        var events = new TestSupport.Events();
        var driver = new GsonFileStoreDriver(TestSupport.gson());
        var url = URI.create("https://example.com");
        var config = new LinkServiceConfig(10, 8);
        UUID owner;
        String id;

        try (var users = new FileStore<>(User.class, this.temp.resolve("users"), driver);
             var links = new FileStore<>(Link.class, this.temp.resolve("links"), driver,
                     (link, consumer) -> consumer.accept("owner", link.owner().toString(), link.id()))) {
            users.init();
            links.init();
            var userService = new StoredUserService(clock, users);
            var linkService = new StoredLinkService(clock, links, events, new RandomCodeGenerator(), config);
            owner = UUID.fromString(userService.register().getId());
            id = linkService.create(owner, url, 2).id();
            var opened = new ArrayList<URI>();
            linkService.follow(id, opened::add);
            assertEquals(List.of(url), opened);
            assertEquals(1, linkService.get(id).visits());
        }

        try (var users = new FileStore<>(User.class, this.temp.resolve("users"), driver);
             var links = new FileStore<>(Link.class, this.temp.resolve("links"), driver,
                     (link, consumer) -> consumer.accept("owner", link.owner().toString(), link.id()))) {
            users.init();
            links.init();
            var userService = new StoredUserService(clock, users);
            var linkService = new StoredLinkService(clock, links, events, new RandomCodeGenerator(), config);
            assertEquals(owner.toString(), userService.login(owner).getId());
            assertEquals(1, TestSupport.collect(linkService.getByOwner(owner)).size());
            assertEquals(1, linkService.get(id).visits());
            linkService.follow(id, uri -> assertEquals(url, uri));
            assertEquals(List.of(id), events.exhausted);
            assertThrows(IllegalStateException.class, () -> linkService.follow(id, uri -> fail("Unexpected follow")));

            clock.advance(10);
            linkService.purgeExpired();
            assertEquals(List.of(id), events.expired);
            assertNull(linkService.get(id));
            assertTrue(TestSupport.collect(linkService.getByOwner(owner)).isEmpty());
            assertFalse(Files.exists(this.temp.resolve("links").resolve(id)));
            assertNotNull(userService.login(owner));
        }
    }
}
