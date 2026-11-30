package com.github.romanqed.shortener.core.model;

import java.time.Instant;
import java.util.UUID;

public record User(UUID id, Instant createdAt) implements Idable {

    @Override
    public String getId() {
        return id.toString();
    }
}
