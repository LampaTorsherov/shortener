package com.github.romanqed.shortener;

import com.github.romanqed.shortener.core.model.Link;
import com.github.romanqed.shortener.core.service.CodeGenerator;
import com.github.romanqed.shortener.core.service.StoredLinkService;
import com.github.romanqed.shortener.core.service.StoredLinkService.LinkServiceConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.github.romanqed.shortener.TestSupport.START;
import static com.github.romanqed.shortener.TestSupport.collect;
import static org.junit.jupiter.api.Assertions.*;

final class StoredLinkServiceTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final URI URL = URI.create("https://example.com/resource?x=1");
    private static final int TTL = 60;
    private static final int LENGTH = 8;

    private TestSupport.MutableClock clock;
    private TestSupport.MemoryStore<Link> store;
    private TestSupport.Events events;
    private CodeGenerator generator;
    private StoredLinkService service;

    @BeforeEach
    void setUp() {
        this.clock = new TestSupport.MutableClock();
        this.store = new TestSupport.MemoryStore<>();
        this.events = new TestSupport.Events();
        var sequence = new AtomicInteger();
        this.generator = length -> String.format(Locale.ROOT, "%0" + length + "d", sequence.incrementAndGet());
        this.service = newService(TTL, this.generator);
    }

    private StoredLinkService newService(int ttl, CodeGenerator generator) {
        return new StoredLinkService(this.clock, this.store, this.events, generator,
                new LinkServiceConfig(ttl, LENGTH));
    }

    @Test
    void createsLinkWithCorrectFields() {
        var link = this.service.create(OWNER, URL, 5);

        assertNotNull(link.id());
        assertEquals(LENGTH, link.id().length());
        assertEquals(OWNER, link.owner());
        assertEquals(URL, link.url());
        assertEquals(5, link.limit());
        assertEquals(0, link.visits());
        assertEquals(START.plusSeconds(TTL), link.expiresAt());
        assertFalse(link.exhausted());
        assertEquals(link.id(), this.service.get(link.id()).id());
    }

    @Test
    void sameUrlForDifferentOwnersProducesDifferentLinks() {
        var first = this.service.create(OWNER, URL, 5);
        var second = this.service.create(OTHER, URL, 5);

        assertNotEquals(first.id(), second.id());
        assertEquals(first.url(), second.url());
        assertEquals(List.of(first.id()), collect(this.service.getByOwner(OWNER)).stream().map(Link::id).toList());
        assertEquals(List.of(second.id()), collect(this.service.getByOwner(OTHER)).stream().map(Link::id).toList());
    }

    @Test
    void ownerCanHaveMultipleLinks() {
        var first = this.service.create(OWNER, URL, 5);
        var second = this.service.create(OWNER, URL, 5);

        assertNotEquals(first.id(), second.id());
        var ids = collect(this.service.getByOwner(OWNER)).stream().map(Link::id).toList();
        assertEquals(2, ids.size());
        assertTrue(ids.containsAll(List.of(first.id(), second.id())));
        assertTrue(collect(this.service.getByOwner(OTHER)).isEmpty());
    }

    @Test
    void retriesCodeCollisionWithoutOverwritingExistingLink() {
        var codes = new ArrayDeque<>(List.of("AAAAAAAA", "AAAAAAAA", "BBBBBBBB"));
        var service = newService(TTL, length -> codes.removeFirst());
        var first = service.create(OWNER, URL, 1);
        var second = service.create(OTHER, URL, 2);

        assertEquals("AAAAAAAA", first.id());
        assertEquals("BBBBBBBB", second.id());
        assertEquals(OWNER, service.get(first.id()).owner());
        assertTrue(codes.isEmpty());
    }

    @Test
    void followPassesOriginalUriAndIncrementsVisits() {
        var link = this.service.create(OWNER, URL, 3);
        var opened = new ArrayList<URI>();

        this.service.follow(link.id(), opened::add);

        assertEquals(List.of(URL), opened);
        assertEquals(1, this.service.get(link.id()).visits());
        assertTrue(this.events.exhausted.isEmpty());
    }

    @Test
    void blocksAfterLastPermittedVisitAndKeepsLink() {
        var link = this.service.create(OWNER, URL, 2);
        var opened = new ArrayList<URI>();
        this.service.follow(link.id(), opened::add);
        this.service.follow(link.id(), opened::add);

        assertThrows(IllegalStateException.class, () -> this.service.follow(link.id(), opened::add));
        assertEquals(List.of(URL, URL), opened);
        assertEquals(2, this.service.get(link.id()).visits());
        assertTrue(this.service.get(link.id()).exhausted());
    }

    @Test
    void emitsExhaustionOnlyOnceUntilStateChanges() {
        var link = this.service.create(OWNER, URL, 1);
        this.service.follow(link.id(), uri -> {
        });
        assertThrows(IllegalStateException.class, () -> this.service.follow(link.id(), uri -> fail("Unexpected follow")));

        assertEquals(List.of(link.id()), this.events.exhausted);
    }

    @Test
    void failedFollowDoesNotConsumeVisit() {
        var link = this.service.create(OWNER, URL, 1);
        var cause = new IllegalStateException("Browser unavailable");

        this.service.follow(link.id(), uri -> {
            throw cause;
        });

        assertEquals(0, this.service.get(link.id()).visits());
        assertEquals(1, this.events.failed.size());
        assertSame(cause, this.events.failed.getFirst());
        assertTrue(this.events.exhausted.isEmpty());
    }

    @Test
    void unknownLinkCannotBeFollowed() {
        assertThrows(IllegalArgumentException.class,
                () -> this.service.follow("unknown", uri -> fail("Unexpected follow")));
    }

    @Test
    void followAtExpirationBoundaryDeletesLinkAndEmitsEvent() {
        var link = this.service.create(OWNER, URL, 5);
        this.clock.advance(TTL);

        assertThrows(IllegalStateException.class,
                () -> this.service.follow(link.id(), uri -> fail("Expired link opened")));
        assertNull(this.service.get(link.id()));
        assertEquals(List.of(link.id()), this.events.expired);
        this.service.purgeExpired();
        assertEquals(1, this.events.expired.size());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 10, 120})
    void purgeRespectsConfiguredTtl(int ttl) {
        var service = newService(ttl, this.generator);
        var link = service.create(OWNER, URL, 5);
        assertEquals(START.plusSeconds(ttl), link.expiresAt());

        this.clock.advance(ttl - 1L);
        service.purgeExpired();
        assertNotNull(service.get(link.id()));
        assertTrue(this.events.expired.isEmpty());

        this.clock.advance(1);
        service.purgeExpired();
        assertNull(service.get(link.id()));
        assertEquals(List.of(link.id()), this.events.expired);
    }

    @Test
    void purgeDeletesOnlyExpiredLinksIncludingExhaustedOnes() {
        var expired = this.service.create(OWNER, URL, 1);
        this.service.follow(expired.id(), uri -> {
        });
        this.clock.advance(10);
        var active = this.service.create(OTHER, URL, 5);
        this.clock.advance(TTL - 10);

        this.service.purgeExpired();
        this.service.purgeExpired();

        assertNull(this.service.get(expired.id()));
        assertNotNull(this.service.get(active.id()));
        assertEquals(List.of(expired.id()), this.events.expired);
    }

    @Test
    void changesLimitWithoutResettingVisitsOrTtl() {
        var link = this.service.create(OWNER, URL, 5);
        this.service.follow(link.id(), uri -> {
        });
        this.service.changeLimit(link.id(), OWNER, 10);

        var updated = this.service.get(link.id());
        assertEquals(10, updated.limit());
        assertEquals(1, updated.visits());
        assertEquals(START.plusSeconds(TTL), updated.expiresAt());
    }

    @Test
    void raisingLimitRestoresExhaustedLink() {
        var link = this.service.create(OWNER, URL, 1);
        this.service.follow(link.id(), uri -> {
        });
        this.service.changeLimit(link.id(), OWNER, 2);
        assertFalse(this.service.get(link.id()).exhausted());

        this.service.follow(link.id(), uri -> {
        });
        assertTrue(this.service.get(link.id()).exhausted());
        assertEquals(List.of(link.id(), link.id()), this.events.exhausted);
    }

    @Test
    void loweringLimitToVisitCountExhaustsLink() {
        var link = this.service.create(OWNER, URL, 5);
        this.service.follow(link.id(), uri -> {
        });
        this.service.changeLimit(link.id(), OWNER, 1);

        assertTrue(this.service.get(link.id()).exhausted());
        assertEquals(List.of(link.id()), this.events.exhausted);
    }

    @Test
    void cannotLowerLimitBelowVisitCount() {
        var link = this.service.create(OWNER, URL, 5);
        this.service.follow(link.id(), uri -> {
        });
        this.service.follow(link.id(), uri -> {
        });

        assertThrows(IllegalArgumentException.class, () -> this.service.changeLimit(link.id(), OWNER, 1));
        assertEquals(5, this.service.get(link.id()).limit());
        assertEquals(2, this.service.get(link.id()).visits());
    }

    @Test
    void cannotChangeSomeoneElsesLink() {
        var link = this.service.create(OWNER, URL, 5);
        assertThrows(IllegalStateException.class, () -> this.service.changeLimit(link.id(), OTHER, 10));
        assertEquals(5, this.service.get(link.id()).limit());
    }

    @Test
    void cannotDeleteSomeoneElsesLink() {
        var link = this.service.create(OWNER, URL, 5);
        assertThrows(IllegalStateException.class, () -> this.service.delete(link.id(), OTHER));
        assertNotNull(this.service.get(link.id()));
    }

    @Test
    void ownerCanDeleteLink() {
        var link = this.service.create(OWNER, URL, 5);
        this.service.delete(link.id(), OWNER);
        assertNull(this.service.get(link.id()));
        assertTrue(collect(this.service.getByOwner(OWNER)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"relative/path", "ftp://example.com", "https:/missing-host", "file:///tmp/test"})
    void rejectsInvalidUrls(String url) {
        assertThrows(IllegalArgumentException.class, () -> this.service.create(OWNER, URI.create(url), 5));
        assertTrue(collect(this.store.list()).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void rejectsInvalidLimits(int limit) {
        assertThrows(IllegalArgumentException.class, () -> this.service.create(OWNER, URL, limit));
        var link = this.service.create(OWNER, URL, 5);
        assertThrows(IllegalArgumentException.class, () -> this.service.changeLimit(link.id(), OWNER, limit));
        assertEquals(5, this.service.get(link.id()).limit());
    }
}
