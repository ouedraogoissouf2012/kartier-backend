package com.kartier.infrastructure.persistence.repository;

import com.kartier.domain.model.EtatCompte;
import com.kartier.domain.model.UserRole;
import com.kartier.infrastructure.persistence.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * Activation, rôle et version des jetons d'un compte, lus à chaque requête authentifiée (#29) : une ligne par sa clé
     * primaire, sans charger l'entité (ni mot de passe, ni profil).
     */
    @Query("""
        SELECT new com.kartier.domain.model.EtatCompte(u.actif, u.role, u.versionJetons)
        FROM UserEntity u WHERE u.id = :id
        """)
    Optional<EtatCompte> findEtatCompte(@Param("id") UUID id);
}
