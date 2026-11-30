package com.github.romanqed.shortener.infra;

import java.io.Reader;
import java.io.Writer;

public interface FileStoreDriver {
    <T> T read(Class<T> type, Reader reader);

    <T> void write(Writer writer, T t);
}
