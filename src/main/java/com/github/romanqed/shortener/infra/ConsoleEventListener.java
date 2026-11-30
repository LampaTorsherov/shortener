package com.github.romanqed.shortener.infra;

import com.github.romanqed.shortener.core.model.Link;
import com.github.romanqed.shortener.core.service.EventListener;

public final class ConsoleEventListener implements EventListener {

    @Override
    public void onExhausted(Link link) {
        System.out.printf(
                "Link '%s' has reached its visit limit (%d/%d). " +
                        "Create a new link or increase the limit.%n",
                link.id(),
                link.visits(),
                link.limit()
        );
    }

    @Override
    public void onExpired(Link link) {
        System.out.printf("Link '%s' has expired and been deleted. Create a new link.%n", link.id());
    }

    @Override
    public void onFollowFail(Throwable cause) {
        System.err.printf("Failed to open link: %s%n", cause.getMessage());
    }
}
