package com.github.romanqed.shortener.core.service;

import com.github.romanqed.shortener.core.model.User;

import java.util.UUID;

public interface UserService {
    User register();

    User login(UUID id);
}
