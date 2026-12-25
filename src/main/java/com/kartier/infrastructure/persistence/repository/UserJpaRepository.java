package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.persistence.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserJpaRepository extends JpaRepository<UserEntity, UUID> {
    Optional<UserEntity> findByEmail(String email);
    boolean existsByEmail(String email);
    long countByRole(UserRole role);

    /** Identifiants des administrateurs actifs, du plus ancien compte au plus récent (#9 : notifications des litiges). */
    @Query("""
        SELECT u.id FROM UserEntity u
        WHERE u.role = com.kartier.domain.model.UserRole.ADMIN AND u.actif = true
        ORDER BY u.createdAt, u.id
        """)
    List<UUID> findIdsAdministrateursActifs();
}
