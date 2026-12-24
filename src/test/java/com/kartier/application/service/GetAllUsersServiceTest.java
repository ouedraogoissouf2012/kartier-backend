package com.kartier.application.service;

import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GetAllUsersServiceTest {

    private InMemoryUserStore users;
    private GetAllUsersService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        service = new GetAllUsersService(users);
    }

    @Test
    @DisplayName("renvoie tous les comptes : clients, prestataires et administrateurs")
    void renvoieTousLesComptes() {
        User client = Utilisateurs.client(UUID.randomUUID());
        User prestataire = Utilisateurs.prestataire(UUID.randomUUID());
        User admin = Utilisateurs.admin(UUID.randomUUID());
        users.existe(client);
        users.existe(prestataire);
        users.existe(admin);

        assertThat(service.execute()).containsExactlyInAnyOrder(client, prestataire, admin);
    }

    @Test
    @DisplayName("aucun compte : liste vide")
    void aucunCompte() {
        assertThat(service.execute()).isEmpty();
    }
}
