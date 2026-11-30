package com.github.romanqed.shortener.core.service;

import com.github.romanqed.shortener.core.model.Link;

import java.net.URI;
import java.util.UUID;

public interface LinkService {
    Link get(String id);

    void follow(String id, Follower follower);

    Iterable<Link> getByOwner(UUID owner);

    Link create(UUID owner, URI uri, int limit);

    void changeLimit(String id, UUID owner, int limit);

    void delete(String id, UUID owner);

    void purgeExpired();
}
