package com.github.romanqed.shortener;

import com.github.romanqed.shortener.core.model.Link;
import com.github.romanqed.shortener.core.model.User;
import com.github.romanqed.shortener.infra.FileStore;
import com.github.romanqed.shortener.infra.GsonFileStoreDriver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.github.romanqed.shortener.TestSupport.START;
import static com.github.romanqed.shortener.TestSupport.collect;
import static org.junit.jupiter.api.Assertions.*;

final class FileStoreTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final URI URL = URI.create("https://example.com/resource?x=1");

    @TempDir
    Path temp;

    private static Link link(String id, UUID owner) {
        var link = new Link();
        link.setId(id);
        link.setOwner(owner);
        link.setUrl(URL);
        link.setLimit(5);
        link.setVisits(0);
        link.setExpiresAt(START.plusSeconds(60).plusNanos(123456789));
        return link;
    }

    private static Set<String> ids(Iterable<Link> links) {
        return collect(links).stream().map(Link::id).collect(Collectors.toSet());
    }

    private FileStore<Link> openLinks() {
        var store = new FileStore<>(Link.class, this.temp.resolve("links"),
                new GsonFileStoreDriver(TestSupport.gson()),
                (link, consumer) -> consumer.accept("owner", link.owner().toString(), link.id()));
        store.init();
        return store;
    }

    @Test
    void initializesEmptyStore() {
        try (var store = openLinks()) {
            assertNull(store.get("missing"));
            assertTrue(collect(store.list()).isEmpty());
            assertTrue(collect(store.getBy("owner", OWNER.toString())).isEmpty());
            assertTrue(collect(store.getBy("unknown", "value")).isEmpty());
        }
        assertTrue(Files.isRegularFile(this.temp.resolve("links/data.json")));
    }

    @Test
    void writesReadsUpdatesAndDeletesEntity() {
        try (var store = openLinks()) {
            var original = link("link1", OWNER);
            store.put(original);

            var restored = store.get(original.id());
            assertNotNull(restored);
            assertNotSame(original, restored);
            assertEquals(original.id(), restored.id());
            assertEquals(original.owner(), restored.owner());
            assertEquals(original.url(), restored.url());
            assertEquals(original.expiresAt(), restored.expiresAt());
            assertEquals(original.limit(), restored.limit());
            assertEquals(original.visits(), restored.visits());

            restored.setVisits(2);
            assertEquals(0, store.get(original.id()).visits());
            store.put(restored);
            assertEquals(2, store.get(original.id()).visits());
            assertEquals(Set.of("link1"), ids(store.list()));

            store.delete(original.id());
            assertNull(store.get(original.id()));
            assertTrue(collect(store.list()).isEmpty());
            assertFalse(Files.exists(this.temp.resolve("links/link1")));
        }
    }

    @Test
    void queriesSecondaryIndexWithoutReturningOtherOwners() {
        try (var store = openLinks()) {
            store.put(link("link1", OWNER));
            store.put(link("link2", OWNER));
            store.put(link("link3", OTHER));

            assertEquals(Set.of("link1", "link2"), ids(store.getBy("owner", OWNER.toString())));
            assertEquals(Set.of("link3"), ids(store.getBy("owner", OTHER.toString())));
            assertTrue(collect(store.getBy("owner", UUID.randomUUID().toString())).isEmpty());
        }
    }

    @Test
    void updatingIndexedFieldRemovesOldIndexEntry() {
        try (var store = openLinks()) {
            var original = link("link1", OWNER);
            store.put(original);
            original.setOwner(OTHER);
            store.put(original);

            assertTrue(collect(store.getBy("owner", OWNER.toString())).isEmpty());
            assertEquals(Set.of("link1"), ids(store.getBy("owner", OTHER.toString())));
        }
    }

    @Test
    void bulkDeletionRemovesFilesAndIndexEntries() {
        try (var store = openLinks()) {
            store.put(link("link1", OWNER));
            store.put(link("link2", OTHER));
            store.put(link("link3", OWNER));

            store.deleteAll(Set.of("link1", "link2", "missing"));

            assertNull(store.get("link1"));
            assertNull(store.get("link2"));
            assertEquals(Set.of("link3"), ids(store.list()));
            assertEquals(Set.of("link3"), ids(store.getBy("owner", OWNER.toString())));
            assertTrue(collect(store.getBy("owner", OTHER.toString())).isEmpty());
            assertFalse(Files.exists(this.temp.resolve("links/link1")));
            assertFalse(Files.exists(this.temp.resolve("links/link2")));
        }
    }

    @Test
    void restoresCatalogEntitiesAndIndexesAfterReopen() {
        var original = link("link1", OWNER);
        original.setVisits(3);
        try (var store = openLinks()) {
            store.put(original);
            store.put(link("link2", OTHER));
            store.put(link("link3", OWNER));
            store.delete("link3");
        }

        try (var store = openLinks()) {
            var restored = store.get("link1");
            assertNotNull(restored);
            assertEquals(3, restored.visits());
            assertEquals(original.limit(), restored.limit());
            assertEquals(original.expiresAt(), restored.expiresAt());
            assertEquals(original.url(), restored.url());
            assertEquals(Set.of("link1", "link2"), ids(store.list()));
            assertEquals(Set.of("link1"), ids(store.getBy("owner", OWNER.toString())));
            assertEquals(Set.of("link2"), ids(store.getBy("owner", OTHER.toString())));
            assertNull(store.get("link3"));
        }
    }

    @Test
    void persistsUserRecord() {
        var original = new User(OWNER, START.plusNanos(123456789));
        var base = this.temp.resolve("users");
        var driver = new GsonFileStoreDriver(TestSupport.gson());
        try (var store = new FileStore<>(User.class, base, driver)) {
            store.init();
            store.put(original);
        }
        try (var store = new FileStore<>(User.class, base, driver)) {
            store.init();
            assertEquals(original, store.get(original.getId()));
        }
    }
}
