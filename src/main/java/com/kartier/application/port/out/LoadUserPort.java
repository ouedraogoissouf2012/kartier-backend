package com.kartier.application.port.out;

import com.kartier.domain.model.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoadUserPort {
    Optional<User> findByEmail(String email);
    Optional<User> findById(UUID id);
    boolean existsByEmail(String email);
    List<User> findAll();
}
