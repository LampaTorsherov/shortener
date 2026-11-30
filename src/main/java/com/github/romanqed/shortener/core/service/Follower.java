package com.github.romanqed.shortener.core.service;

import java.net.URI;

@FunctionalInterface
public interface Follower {
    void follow(URI uri);
}
