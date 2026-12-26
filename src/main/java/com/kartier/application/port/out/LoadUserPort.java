package com.kartier.application.port.out;

import com.kartier.domain.model.User;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.Optional;
import java.util.UUID;

public interface LoadUserPort {
    Optional<User> findByEmail(String email);
    Optional<User> findById(UUID id);
    boolean existsByEmail(String email);

    /**
     * Une page de tous les comptes, l'inscription la plus récente d'abord (date d'inscription, puis identifiant
     * décroissant), après le curseur de la pagination (#32, ADR 0013).
     */
    Tranche<User> findAll(Pagination pagination);
}
