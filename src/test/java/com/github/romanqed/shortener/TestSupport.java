package com.github.romanqed.shortener;

import com.github.romanqed.shortener.core.model.Idable;
import com.github.romanqed.shortener.core.model.Link;
import com.github.romanqed.shortener.core.service.EventListener;
import com.github.romanqed.shortener.core.service.Store;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

final class TestSupport {
    static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

    private TestSupport() {
    }

    static <T> List<T> collect(Iterable<T> iterable) {
        var result = new ArrayList<T>();
        iterable.forEach(result::add);
        return result;
    }

    static Gson gson() {
        return new GsonBuilder()
                .registerTypeAdapter(Instant.class, new TypeAdapter<Instant>() {
                    @Override
                    public void write(JsonWriter out, Instant value) throws IOException {
                        out.value(value.toString());
                    }

                    @Override
                    public Instant read(JsonReader in) throws IOException {
                        return Instant.parse(in.nextString());
                    }
                }.nullSafe())
                .create();
    }

    static final class MutableClock extends Clock {
        private final AtomicReference<Instant> now;
        private final ZoneId zone;

        MutableClock() {
            this(new AtomicReference<>(START), ZoneOffset.UTC);
        }

        private MutableClock(AtomicReference<Instant> now, ZoneId zone) {
            this.now = now;
            this.zone = zone;
        }

        void advance(long seconds) {
            this.now.updateAndGet(value -> value.plus(Duration.ofSeconds(seconds)));
        }

        @Override
        public ZoneId getZone() {
            return this.zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(this.now, zone);
        }

        @Override
        public Instant instant() {
            return this.now.get();
        }
    }

    static final class MemoryStore<T extends Idable> implements Store<T> {
        private final Map<String, T> data = new LinkedHashMap<>();

        @Override
        public T get(String id) {
            return this.data.get(id);
        }

        @Override
        public Iterable<T> getBy(String key, String value) {
            if (!"owner".equals(key)) {
                return List.of();
            }
            return this.data.values().stream()
                    .filter(item -> item instanceof Link link && link.owner().toString().equals(value))
                    .toList();
        }

        @Override
        public void put(T item) {
            this.data.put(item.getId(), item);
        }

        @Override
        public void delete(String id) {
            this.data.remove(id);
        }

        @Override
        public void deleteAll(Set<String> ids) {
            ids.forEach(this.data::remove);
        }

        @Override
        public Iterable<T> list() {
            return List.copyOf(this.data.values());
        }
    }

    static final class Events implements EventListener {
        final List<String> exhausted = new ArrayList<>();
        final List<String> expired = new ArrayList<>();
        final List<Throwable> failed = new ArrayList<>();

        @Override
        public void onExhausted(Link link) {
            this.exhausted.add(link.id());
        }

        @Override
        public void onExpired(Link link) {
            this.expired.add(link.id());
        }

        @Override
        public void onFollowFail(Throwable cause) {
            this.failed.add(cause);
        }
    }
}
