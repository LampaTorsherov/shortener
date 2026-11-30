package com.github.romanqed.shortener;

import com.github.romanqed.shortener.core.model.Link;
import com.github.romanqed.shortener.core.model.User;
import com.github.romanqed.shortener.core.service.StoredLinkService;
import com.github.romanqed.shortener.core.service.StoredUserService;
import com.github.romanqed.shortener.infra.*;
import com.github.romanqed.shortener.ui.ConsoleApplication;
import com.google.gson.GsonBuilder;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class Main {

    static void main(String[] args) {
        var clock = Clock.systemUTC();
        var gson = new GsonBuilder()
                .registerTypeAdapter(Instant.class, new InstantTypeAdapter().nullSafe())
                .setPrettyPrinting()
                .create();
        var configPath = args.length == 0 ? Path.of("config.json") : Path.of(args[0]);

        var config = Config.load(configPath, gson);
        var driver = new GsonFileStoreDriver(gson);
        var base = Path.of("storage");

        try (var users = new FileStore<>(User.class, base.resolve("users"), driver);
             var links = new FileStore<>(Link.class, base.resolve("links"), driver,
                     (link, consumer) ->
                             consumer.accept("owner", link.owner().toString(), link.id())
             )
        ) {
            users.init();
            links.init();
            var userService = new StoredUserService(clock, users);
            var linkConfig = new StoredLinkService.LinkServiceConfig(config.ttl(), config.codeLength());
            var linkService = new StoredLinkService(
                    clock,
                    links,
                    new ConsoleEventListener(),
                    new RandomCodeGenerator(),
                    linkConfig
            );

            var console = new ConsoleApplication(
                    userService,
                    linkService,
                    new BrowserFollower(),
                    config.defaultLimit()
            );

            linkService.purgeExpired();

            try (var executor = Executors.newSingleThreadScheduledExecutor()) {
                var cleanup = executor.scheduleWithFixedDelay(() -> {
                    try {
                        linkService.purgeExpired();
                    } catch (RuntimeException e) {
                        System.err.println("Cleanup failed: " + e.getMessage());
                    }
                }, config.cleanupInterval(), config.cleanupInterval(), TimeUnit.SECONDS);
                try {
                    console.run();
                } finally {
                    cleanup.cancel(false);
                }
            }
        }
    }
}
