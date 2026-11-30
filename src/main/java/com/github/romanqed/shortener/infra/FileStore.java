package com.github.romanqed.shortener.infra;

import com.github.romanqed.shortener.core.model.Idable;
import com.github.romanqed.shortener.core.service.Store;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class FileStore<T extends Idable> implements Store<T>, AutoCloseable {
    private static final String STORE_DATA_FILE = "data.json";
    private final Class<T> type;
    private final Path base;
    private final FileStoreDriver driver;
    private final IndexHook<T>[] hooks;
    private Catalog<T> catalog;

    @SafeVarargs
    public FileStore(Class<T> type, Path base, FileStoreDriver driver, IndexHook<T>... hooks) {
        this.type = type;
        this.base = base;
        this.driver = driver;
        this.hooks = hooks;
    }

    private static <T> T read(Class<T> type, Path path, FileStoreDriver driver) {
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return driver.read(type, reader);
        } catch (IOException e) {
            throw new RuntimeException("Cannot read file", e);
        }
    }

    private static <T> void write(Path path, T t, FileStoreDriver driver) {
        try (var writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            driver.write(writer, t);
        } catch (IOException e) {
            throw new RuntimeException("Cannot write file", e);
        }
    }

    public void init() {
        if (this.catalog != null) {
            return;
        }
        try {
            Files.createDirectories(this.base);
        } catch (IOException e) {
            throw new RuntimeException("Cannot create store directory", e);
        }
        var dataFile = this.base.resolve(STORE_DATA_FILE);
        var data = Files.exists(dataFile) ? read(Data.class, dataFile, this.driver) : new Data(new String[0], new HashMap<>());
        this.catalog = Catalog.load(data, this.type, this.base, this.driver, this.hooks);
    }

    @Override
    public void close() {
        if (this.catalog == null) {
            return;
        }
        try {
            var data = this.catalog.save();
            var dataFile = this.base.resolve(STORE_DATA_FILE);
            write(dataFile, data, this.driver);
        } finally {
            this.catalog = null;
        }
    }

    @Override
    public T get(String id) {
        return this.catalog.read(id);
    }

    @Override
    public Iterable<T> getBy(String key, String value) {
        var index = this.catalog.getIndex(key);
        if (index == null) {
            return List.of();
        }
        var ids = index.get(value);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return this.readAll(ids);
    }

    @Override
    public void put(T t) {
        this.catalog.write(t);
    }

    @Override
    public void delete(String id) {
        this.catalog.delete(id);
    }

    @Override
    public void deleteAll(Set<String> ids) {
        this.catalog.deleteAll(ids);
    }

    @Override
    public Iterable<T> list() {
        return this.readAll(this.catalog.files.keySet());
    }

    private List<T> readAll(Collection<String> ids) {
        var ret = new ArrayList<T>(ids.size());
        for (var id : ids) {
            var item = this.catalog.read(id);
            if (item != null) {
                ret.add(item);
            }
        }
        return ret;
    }

    private record Catalog<T extends Idable>(Class<T> type, Path base, FileStoreDriver driver, Map<String, Path> files,
                                             Map<String, Index> indexes, IndexHook<T>[] hooks) {

        static <T extends Idable> Catalog<T> load(Data data, Class<T> type, Path base, FileStoreDriver driver, IndexHook<T>[] hooks) {
            var files = new HashMap<String, Path>();
            for (var id : data.list) {
                var file = base.resolve(id);
                if (!Files.exists(file)) {
                    continue;
                }
                files.put(id, file);
            }
            var indexes = new HashMap<String, Index>();
            data.indexes.forEach((k, v) -> indexes.put(k, new Index(v.data)));
            return new Catalog<>(type, base, driver, files, indexes, hooks);
        }

        T read(String id) {
            var file = this.files.get(id);
            if (file == null) {
                return null;
            }
            return FileStore.read(type, file, this.driver);
        }

        void write(T t) {
            var id = t.getId();
            var file = this.base.resolve(id);
            FileStore.write(file, t, this.driver);
            if (this.files.put(id, file) != null) {
                this.indexes.values().forEach(index -> index.delete(id));
            }
            for (var hook : this.hooks) {
                hook.index(t, (field, value, iId) -> this.ensureIndex(field).mark(value, iId));
            }
        }

        void delete(String id) {
            var file = this.files.remove(id);
            if (file == null) {
                return;
            }
            this.indexes.values().forEach(index -> index.delete(id));
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                throw new RuntimeException("Cannot delete file for id " + id, e);
            }
        }

        void deleteAll(Set<String> ids) {
            var toDelete = new ArrayList<Path>();
            for (var id : ids) {
                var file = this.files.remove(id);
                if (file != null) {
                    toDelete.add(file);
                }
            }
            this.indexes.values().forEach(index -> index.deleteAll(ids));
            try {
                for (var path : toDelete) {
                    Files.deleteIfExists(path);
                }
            } catch (IOException e) {
                throw new RuntimeException("Cannot delete files for ids " + ids, e);
            }
        }

        Index getIndex(String field) {
            return this.indexes.get(field);
        }

        Index ensureIndex(String field) {
            return this.indexes.computeIfAbsent(field, (_) -> new Index(new HashMap<>()));
        }

        Data save() {
            var list = this.files.keySet().toArray(new String[0]);
            var indexes = new HashMap<String, IndexData>();
            this.indexes.forEach((k, v) -> indexes.put(k, v.save()));
            return new Data(list, indexes);
        }
    }

    private record Index(Map<String, Set<String>> data) {

        Set<String> get(String value) {
            return this.data.get(value);
        }

        void mark(String value, String id) {
            var set = this.data.computeIfAbsent(value, (_) -> new HashSet<>());
            set.add(id);
        }

        void delete(String id) {
            this.data.values().removeIf(set -> {
                set.remove(id);
                return set.isEmpty();
            });
        }

        void deleteAll(Set<String> ids) {
            this.data.values().removeIf(set -> {
                set.removeAll(ids);
                return set.isEmpty();
            });
        }

        IndexData save() {
            return new IndexData(this.data);
        }
    }

    private record Data(String[] list, Map<String, IndexData> indexes) {
    }

    private record IndexData(Map<String, Set<String>> data) {
    }
}
