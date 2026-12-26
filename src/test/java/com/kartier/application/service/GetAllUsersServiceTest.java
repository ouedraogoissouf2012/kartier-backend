package com.kartier.application.service;

import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.model.User;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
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

        Tranche<User> lus = service.execute(Pagination.premiere());

        assertThat(lus.elements()).containsExactlyInAnyOrder(client, prestataire, admin);
        assertThat(lus.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("la pagination demandée est appliquée : chaque compte lu une fois, en suivant les curseurs (#32)")
    void pagination() {
        List<User> tous = List.of(Utilisateurs.client(UUID.randomUUID()), Utilisateurs.prestataire(UUID.randomUUID()),
            Utilisateurs.admin(UUID.randomUUID()));
        tous.forEach(users::existe);

        Tranche<User> page1 = service.execute(new Pagination(2, null));
        Tranche<User> page2 = service.execute(new Pagination(2, page1.suivant()));
        List<User> lus = new ArrayList<>(page1.elements());
        lus.addAll(page2.elements());

        assertThat(page1.elements()).hasSize(2);
        assertThat(page2.curseurSuivant()).isEmpty();
        assertThat(lus).containsExactlyInAnyOrderElementsOf(tous);
    }

    @Test
    @DisplayName("aucun compte : page vide")
    void aucunCompte() {
        assertThat(service.execute(Pagination.premiere()).elements()).isEmpty();
    }
}
