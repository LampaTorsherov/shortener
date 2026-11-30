package com.github.romanqed.shortener;

import com.github.romanqed.shortener.core.model.User;
import com.github.romanqed.shortener.core.service.StoredUserService;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class StoredUserServiceTest {
    private final TestSupport.MemoryStore<User> store = new TestSupport.MemoryStore<>();
    private final StoredUserService service = new StoredUserService(new TestSupport.MutableClock(), this.store);

    @Test
    void registersAndStoresUserWithV4Uuid() {
        var user = this.service.register();
        var id = UUID.fromString(user.getId());

        assertEquals(4, id.version());
        assertEquals(TestSupport.START, user.createdAt());
        assertEquals(user, this.store.get(id.toString()));
    }

    @Test
    void registeredUsersHaveDifferentIdsAndCanLogIn() {
        var first = this.service.register();
        var second = this.service.register();

        assertNotEquals(first.getId(), second.getId());
        assertEquals(first, this.service.login(UUID.fromString(first.getId())));
        assertEquals(second, this.service.login(UUID.fromString(second.getId())));
    }

    @Test
    void rejectsUnknownUser() {
        var error = assertThrows(IllegalArgumentException.class,
                () -> this.service.login(new UUID(0, 0)));
        assertEquals("Invalid user id", error.getMessage());
        assertTrue(TestSupport.collect(this.store.list()).isEmpty());
    }
}
