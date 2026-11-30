package com.github.romanqed.shortener;

import com.google.gson.Gson;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public record Config(int ttl, int defaultLimit, int cleanupInterval, int codeLength) {

    public Config {
        if (ttl <= 0) {
            throw new IllegalArgumentException("Invalid TTL");
        }
        if (cleanupInterval <= 0) {
            throw new IllegalArgumentException("Invalid cleanup interval");
        }
        if (codeLength <= 0) {
            throw new IllegalArgumentException("Invalid code length");
        }
    }

    public static Config load(Path path, Gson gson) {
        try (var reader = Files.newBufferedReader(path)) {
            var config = gson.fromJson(reader, Config.class);
            if (config == null) {
                throw new IllegalArgumentException("Empty config");
            }
            return config;
        } catch (IOException e) {
            throw new RuntimeException("Cannot read config", e);
        }
    }
}
