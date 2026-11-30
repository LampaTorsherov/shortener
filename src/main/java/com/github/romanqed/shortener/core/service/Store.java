package com.github.romanqed.shortener.core.service;

import com.github.romanqed.shortener.core.model.Idable;

import java.util.Set;

public interface Store<T extends Idable> {
    T get(String id);

    Iterable<T> getBy(String key, String value);

    void put(T t);

    void delete(String id);

    void deleteAll(Set<String> ids);

    Iterable<T> list();
}
