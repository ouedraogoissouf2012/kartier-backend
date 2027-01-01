package com.kartier.application.fake;

import com.kartier.application.port.out.LireEtatComptePort;
import com.kartier.application.port.out.LoadAdministrateursPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.EtatCompte;
import com.kartier.domain.model.User;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de lecture, d'enregistrement et de mise à jour des utilisateurs
 * (substitut LSP de {@code UserPersistenceAdapter} et {@code ProfilePersistenceAdapter}).
 * Comme les adapters réels, {@link #save} attribue un identifiant aux nouveaux utilisateurs
 * et {@link #update} remplace l'utilisateur entier ; {@link #administrateursActifs} filtre le rôle et l'état du compte ;
 * {@link #etatDe} lit l'état du compte enregistré (#29).
 */
public class InMemoryUserStore implements LoadUserPort, SaveUserPort, UpdateUserPort, LoadAdministrateursPort,
    LireEtatComptePort {

    private final Map<UUID, User> users = new LinkedHashMap<>();
    private final List<User> enregistres = new ArrayList<>();
    private final List<User> misesAJour = new ArrayList<>();

    @Override
    public User save(User user) {
        User persiste = user.getId() != null ? user : user.toBuilder().id(UUID.randomUUID()).build();
        users.put(persiste.getId(), persiste);
        enregistres.add(persiste);
        return persiste;
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return users.values().stream().filter(u -> email.equals(u.getEmail())).findFirst();
    }

    @Override
    public Optional<User> findById(UUID id) {
        return Optional.ofNullable(users.get(id));
    }

    @Override
    public boolean existsByEmail(String email) {
        return findByEmail(email).isPresent();
    }

    /** Comme la requête réelle : l'inscription la plus récente d'abord (date, puis identifiant), par pages (#32). */
    @Override
    public Tranche<User> findAll(Pagination pagination) {
        return PagesEnMemoire.page(users.values(), User::getCreatedAt, User::getId, PagesEnMemoire.Sens.DECROISSANT, pagination);
    }

    @Override
    public List<UUID> administrateursActifs() {
        return users.values().stream().filter(User::isAdmin).filter(User::isActif).map(User::getId).toList();
    }

    @Override
    public Optional<EtatCompte> etatDe(UUID utilisateurId) {
        return findById(utilisateurId).map(User::etatCompte);
    }

    @Override
    public User update(User user) {
        users.put(user.getId(), user);
        misesAJour.add(user);
        return user;
    }

    /** Ajoute un utilisateur existant sans passer par {@link #update} (arrange des tests). */
    public void existe(User user) {
        users.put(user.getId(), user);
    }

    /** Utilisateurs créés par {@link #save}, avec leur identifiant attribué. */
    public List<User> enregistres() {
        return List.copyOf(enregistres);
    }

    /** Utilisateurs tels que reçus par {@link #update}, dans l'ordre d'appel. */
    public List<User> misesAJour() {
        return List.copyOf(misesAJour);
    }
}
