package com.github.romanqed.shortener.core.service;

import com.github.romanqed.shortener.core.model.Link;

public interface EventListener {
    void onExhausted(Link link);

    void onExpired(Link link);

    void onFollowFail(Throwable cause);
}
