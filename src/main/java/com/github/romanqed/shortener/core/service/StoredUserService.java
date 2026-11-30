package com.github.romanqed.shortener.core.service;

import com.github.romanqed.shortener.core.model.User;

import java.time.Clock;
import java.util.UUID;

public final class StoredUserService implements UserService {
    private final Clock clock;
    private final Store<User> store;

    public StoredUserService(Clock clock, Store<User> store) {
        this.clock = clock;
        this.store = store;
    }

    @Override
    public synchronized User register() {
        var ret = new User(UUID.randomUUID(), clock.instant());
        this.store.put(ret);
        return ret;
    }

    @Override
    public synchronized User login(UUID id) {
        var user = this.store.get(id.toString());
        if (user == null) {
            throw new IllegalArgumentException("Invalid user id");
        }
        return user;
    }
}
