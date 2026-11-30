package com.github.romanqed.shortener.infra;

import com.github.romanqed.shortener.core.service.CodeGenerator;

import java.security.SecureRandom;

public final class RandomCodeGenerator implements CodeGenerator {
    private static final char[] ALPHABET =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();

    private final SecureRandom random = new SecureRandom();

    @Override
    public String generate(int length) {
        if (length <= 0) {
            throw new IllegalArgumentException("Invalid code length");
        }
        var ret = new char[length];
        for (var i = 0; i < length; ++i) {
            ret[i] = ALPHABET[this.random.nextInt(ALPHABET.length)];
        }
        return new String(ret);
    }
}
