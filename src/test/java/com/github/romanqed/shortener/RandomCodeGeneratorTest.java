package com.github.romanqed.shortener;

import com.github.romanqed.shortener.infra.RandomCodeGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

final class RandomCodeGeneratorTest {
    private final RandomCodeGenerator generator = new RandomCodeGenerator();

    @ParameterizedTest
    @ValueSource(ints = {1, 8, 64})
    void producesBase62CodeOfRequestedLength(int length) {
        var code = this.generator.generate(length);
        assertEquals(length, code.length());
        assertTrue(code.matches("[0-9A-Za-z]+"));
    }

    @Test
    void rejectsNonPositiveLength() {
        assertThrows(IllegalArgumentException.class, () -> this.generator.generate(0));
        assertThrows(IllegalArgumentException.class, () -> this.generator.generate(-1));
    }
}
