package com.github.romanqed.shortener.infra;

public interface IndexConsumer {
    void accept(String field, String value, String id);
}
