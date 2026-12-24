package com.kartier.application.fake;

import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.User;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de lecture et de mise à jour des utilisateurs
 * (substitut LSP de {@code UserPersistenceAdapter} et {@code ProfilePersistenceAdapter}).
 * Comme l'adapter réel, {@link #update} remplace l'utilisateur entier.
 */
public class InMemoryUserStore implements LoadUserPort, UpdateUserPort {

    private final Map<UUID, User> users = new LinkedHashMap<>();
    private final List<User> misesAJour = new ArrayList<>();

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

    @Override
    public List<User> findAll() {
        return List.copyOf(users.values());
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

    /** Utilisateurs tels que reçus par {@link #update}, dans l'ordre d'appel. */
    public List<User> misesAJour() {
        return List.copyOf(misesAJour);
    }
}
