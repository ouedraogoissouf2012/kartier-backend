package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LireEtatComptePort;
import com.kartier.application.port.out.LoadAdministrateursPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveUserPort;
import com.kartier.domain.model.EtatCompte;
import com.kartier.domain.model.User;
import com.kartier.infrastructure.persistence.mapper.UserPersistenceMapper;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class UserPersistenceAdapter implements SaveUserPort, LoadUserPort, LoadAdministrateursPort, LireEtatComptePort {

    private final UserJpaRepository repository;
    private final UserPersistenceMapper mapper;

    @Override
    public User save(User user) {
        var entity = mapper.toEntity(user);
        var saved = repository.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return repository.findByEmail(email).map(mapper::toDomain);
    }

    @Override
    public Optional<User> findById(UUID id) {
        return repository.findById(id).map(mapper::toDomain);
    }

    @Override
    public boolean existsByEmail(String email) {
        return repository.existsByEmail(email);
    }

    @Override
    public List<UUID> administrateursActifs() {
        return repository.findIdsAdministrateursActifs();
    }

    @Override
    public Optional<EtatCompte> etatDe(UUID utilisateurId) {
        return repository.findEtatCompte(utilisateurId);
    }

    @Override
    public List<User> findAll() {
        return repository.findAll().stream()
            .map(mapper::toDomain)
            .toList();
    }
}
