package com.github.romanqed.shortener.infra;

public interface IndexHook<T> {
    void index(T t, IndexConsumer consumer);
}
