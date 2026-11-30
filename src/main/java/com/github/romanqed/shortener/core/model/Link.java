package com.github.romanqed.shortener.core.model;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

public final class Link implements Idable {
    private String id;
    private UUID owner;
    private URI url;
    private int limit;
    private int visits;
    private Instant expiresAt;

    public boolean exhausted() {
        return visits >= limit;
    }

    public boolean expired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public String id() {
        return id;
    }

    @Override
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public UUID owner() {
        return owner;
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
    }

    public URI url() {
        return url;
    }

    public void setUrl(URI url) {
        this.url = url;
    }

    public int limit() {
        return limit;
    }

    public void setLimit(int limit) {
        this.limit = limit;
    }

    public int visits() {
        return visits;
    }

    public void setVisits(int visits) {
        this.visits = visits;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }
}
