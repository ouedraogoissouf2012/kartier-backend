package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.port.out.LireEtatComptePort;
import com.kartier.application.port.out.LoadAdministrateursPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveUserPort;
import com.kartier.domain.model.EtatCompte;
import com.kartier.domain.model.User;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.infrastructure.persistence.entity.UserEntity;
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
    public Tranche<User> findAll(Pagination pagination) {
        List<UserEntity> lus = pagination.curseur()
            .map(apres -> repository.findPlusRecentsApres(apres.date(), apres.id(), Tranches.limite(pagination)))
            .orElseGet(() -> repository.findPlusRecents(Tranches.limite(pagination)));
        return Tranches.de(lus, pagination, lu -> new Curseur(lu.getCreatedAt(), lu.getId()), mapper::toDomain);
    }
}
