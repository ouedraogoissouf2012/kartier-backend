package com.kartier.application.service;

import com.kartier.application.fake.InMemoryServiceStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.CreateServiceUseCase.Command;
import com.kartier.domain.exception.AccesServiceRefuseException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Publication d'un service (#24) : seul un prestataire actif en base publie ; le rôle du jeton ne suffit pas. Un refus
 * n'écrit rien.
 */
class CreateServiceServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");

    private InMemoryUserStore users;
    private InMemoryServiceStore services;
    private CreateServiceService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        services = new InMemoryServiceStore();
        service = new CreateServiceService(users, services);
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.admin(ADMIN));
    }

    @Test
    @DisplayName("le service est enregistré disponible, avec les données de la commande")
    void enregistreUnServiceDisponible() {
        service.execute(commande(PRESTATAIRE));

        assertThat(services.enregistres()).singleElement().satisfies(s -> {
            assertThat(s.getPrestataireId()).isEqualTo(PRESTATAIRE);
            assertThat(s.getCategorie()).isEqualTo(CategorieService.PLOMBERIE);
            assertThat(s.getTitre()).isEqualTo("Réparation de fuite");
            assertThat(s.getDescription()).isEqualTo("Intervention sous 24 h");
            assertThat(s.getTarif()).isEqualByComparingTo("15000");
            assertThat(s.isDisponible()).isTrue();
        });
    }

    @Test
    @DisplayName("renvoie le service tel qu'enregistré, avec son identifiant")
    void renvoieLeServiceEnregistre() {
        ServiceOffert cree = service.execute(commande(PRESTATAIRE));

        assertThat(cree.getId()).isNotNull();
        assertThat(services.enregistres()).singleElement().isSameAs(cree);
    }

    @Test
    @DisplayName("un client ne publie pas de service : refusé (403), rien n'est enregistré")
    void clientRefuse() {
        assertThatThrownBy(() -> service.execute(commande(CLIENT)))
            .isInstanceOf(AccesServiceRefuseException.class)
            .hasMessage("Seul un prestataire peut publier un service");
        assertThat(services.enregistres()).isEmpty();
    }

    @Test
    @DisplayName("un administrateur non plus : refusé (403), rien n'est enregistré")
    void adminRefuse() {
        assertThatThrownBy(() -> service.execute(commande(ADMIN)))
            .isInstanceOf(AccesServiceRefuseException.class)
            .hasMessage("Seul un prestataire peut publier un service");
        assertThat(services.enregistres()).isEmpty();
    }

    @Test
    @DisplayName("compte absent de la base (jeton d'un compte disparu) : même refus qu'un client")
    void compteInconnuRefuse() {
        assertThatThrownBy(() -> service.execute(commande(UUID.randomUUID())))
            .isInstanceOf(AccesServiceRefuseException.class)
            .hasMessage("Seul un prestataire peut publier un service");
        assertThat(services.enregistres()).isEmpty();
    }

    @Test
    @DisplayName("prestataire désactivé en base, jeton encore valide : refusé (403), rien n'est enregistré")
    void prestataireDesactiveRefuse() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(commande(PRESTATAIRE)))
            .isInstanceOf(AccesServiceRefuseException.class)
            .hasMessage("Compte désactivé");
        assertThat(services.enregistres()).isEmpty();
    }

    @Test
    @DisplayName("client désactivé : refusé pour son rôle, sans apprendre que son compte est désactivé")
    void clientDesactiveRefusePourSonRole() {
        users.existe(Utilisateurs.client(CLIENT).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(commande(CLIENT)))
            .isInstanceOf(AccesServiceRefuseException.class)
            .hasMessage("Seul un prestataire peut publier un service");
        assertThat(services.enregistres()).isEmpty();
    }

    private static Command commande(UUID prestataireId) {
        return new Command(prestataireId, CategorieService.PLOMBERIE, "Réparation de fuite",
            "Intervention sous 24 h", new BigDecimal("15000"));
    }
}
