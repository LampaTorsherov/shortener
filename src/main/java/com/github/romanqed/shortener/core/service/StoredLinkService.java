package com.github.romanqed.shortener.core.service;

import com.github.romanqed.shortener.core.model.Link;

import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Objects;
import java.util.UUID;

public final class StoredLinkService implements LinkService {
    private final Clock clock;
    private final Store<Link> store;
    private final EventListener listener;
    private final CodeGenerator generator;
    private final LinkServiceConfig config;

    public StoredLinkService(Clock clock, Store<Link> store, EventListener listener, CodeGenerator generator, LinkServiceConfig config) {
        this.clock = clock;
        this.store = store;
        this.listener = listener;
        this.generator = generator;
        this.config = config;
    }

    @Override
    public synchronized Link get(String id) {
        return this.store.get(id);
    }

    @Override
    public synchronized void follow(String id, Follower follower) {
        var link = this.store.get(id);
        if (link == null) {
            throw new IllegalArgumentException("Invalid link id");
        }
        if (link.expired(this.clock.instant())) {
            this.store.delete(id);
            this.listener.onExpired(link);
            throw new IllegalStateException("Link has expired");
        }
        if (link.exhausted()) {
            throw new IllegalStateException("Link visit limit exhausted");
        }
        try {
            follower.follow(link.url());
        } catch (Exception e) {
            this.listener.onFollowFail(e);
            return;
        }
        link.setVisits(link.visits() + 1);
        this.store.put(link);
        if (link.exhausted()) {
            this.listener.onExhausted(link);
        }
    }

    @Override
    public synchronized Iterable<Link> getByOwner(UUID owner) {
        return this.store.getBy("owner", owner.toString());
    }

    @Override
    public synchronized Link create(UUID owner, URI uri, int limit) {
        Objects.requireNonNull(owner, "Owner is null");
        Objects.requireNonNull(uri, "URI is null");
        if (limit <= 0) {
            throw new IllegalArgumentException("Invalid visit limit");
        }
        var scheme = uri.getScheme();
        if ((!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) || uri.getHost() == null) {
            throw new IllegalArgumentException("Invalid URL");
        }
        String id;
        do {
            id = this.generator.generate(this.config.length);
        } while (this.store.get(id) != null);
        var link = new Link();
        link.setId(id);
        link.setOwner(owner);
        link.setUrl(uri);
        link.setLimit(limit);
        link.setVisits(0);
        link.setExpiresAt(this.clock.instant().plusSeconds(this.config.ttl));
        this.store.put(link);
        return link;
    }

    @Override
    public synchronized void changeLimit(String id, UUID owner, int limit) {
        var link = this.store.get(id);
        if (link == null) {
            throw new IllegalArgumentException("Invalid link id");
        }
        if (!link.owner().equals(owner)) {
            throw new IllegalStateException("Forbidden to modify someone else's link");
        }
        if (link.expired(this.clock.instant())) {
            throw new IllegalStateException("Link has expired");
        }
        if (limit <= 0 || limit < link.visits()) {
            throw new IllegalArgumentException("Invalid visit limit");
        }
        var exhausted = link.exhausted();
        link.setLimit(limit);
        this.store.put(link);
        if (!exhausted && link.exhausted()) {
            this.listener.onExhausted(link);
        }
    }

    @Override
    public synchronized void delete(String id, UUID owner) {
        var link = this.store.get(id);
        if (link == null) {
            throw new IllegalArgumentException("Invalid link id");
        }
        if (!owner.equals(link.owner())) {
            throw new IllegalStateException("Forbidden to delete someone else's link");
        }
        this.store.delete(id);
    }

    @Override
    public synchronized void purgeExpired() {
        var now = this.clock.instant();
        var expired = new ArrayList<Link>();
        var toDelete = new HashSet<String>();
        for (var link : this.store.list()) {
            if (link.expired(now)) {
                expired.add(link);
                toDelete.add(link.id());
            }
        }
        if (expired.isEmpty()) {
            return;
        }
        this.store.deleteAll(toDelete);
        expired.forEach(this.listener::onExpired);
    }

    public record LinkServiceConfig(int ttl, int length) {
    }
}
