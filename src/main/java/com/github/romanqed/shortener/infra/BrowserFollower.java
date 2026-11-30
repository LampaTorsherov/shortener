package com.github.romanqed.shortener.infra;

import com.github.romanqed.shortener.core.service.Follower;

import java.awt.*;
import java.io.IOException;
import java.net.URI;

public final class BrowserFollower implements Follower {
    private final Desktop desktop;

    public BrowserFollower(Desktop desktop) {
        this.desktop = desktop;
    }

    public BrowserFollower() {
        this(Desktop.getDesktop());
    }

    @Override
    public void follow(URI uri) {
        try {
            this.desktop.browse(uri);
        } catch (IOException e) {
            throw new RuntimeException("Cannot open uri in browser", e);
        }
    }
}
