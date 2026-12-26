package com.kartier.application.service;

import com.kartier.application.fake.InMemoryServiceStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.CreateServiceUseCase.Command;
import com.kartier.domain.exception.AccesServiceRefuseException;
import com.kartier.domain.exception.TarifInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.vo.Tarif;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
            assertThat(s.getTarif()).isEqualTo(new Tarif(15_000));
            assertThat(s.isDisponible()).isTrue();
        });
    }

    @Test
    @DisplayName("sans tarif : le service est enregistré, prix à discuter (#33)")
    void sansTarif() {
        service.execute(commande(PRESTATAIRE, null));

        assertThat(services.enregistres()).singleElement().satisfies(s -> assertThat(s.getTarif()).isNull());
    }

    @ParameterizedTest(name = "« {0} » → {1} FCFA")
    @CsvSource({"1, 1", "15000.0, 15000", "1.5E4, 15000", "10000000, 10000000"})
    @DisplayName("tarif entier de 1 à 10 000 000 FCFA, quelle que soit son écriture : enregistré en francs entiers (#33)")
    void tarifValide(String saisie, long francs) {
        service.execute(commande(PRESTATAIRE, new BigDecimal(saisie)));

        assertThat(services.enregistres()).singleElement().satisfies(s -> assertThat(s.getTarif()).isEqualTo(new Tarif(francs)));
    }

    @ParameterizedTest(name = "« {0} »")
    @ValueSource(strings = {"0", "-1", "-15000", "0.5", "15000.5", "10000001", "1E+12"})
    @DisplayName("tarif nul, négatif, décimal ou au-delà de 10 000 000 FCFA : refusé (400), rien n'est enregistré (#33)")
    void tarifInvalide(String saisie) {
        assertThatThrownBy(() -> service.execute(commande(PRESTATAIRE, new BigDecimal(saisie))))
            .isInstanceOf(TarifInvalideException.class);
        assertThat(services.enregistres()).isEmpty();
    }

    @Test
    @DisplayName("l'accès est contrôlé avant le tarif : un compte refusé n'apprend rien de la validité de sa saisie (#33)")
    void accesAvantTarif() {
        assertThatThrownBy(() -> service.execute(commande(CLIENT, new BigDecimal("-1"))))
            .isInstanceOf(AccesServiceRefuseException.class)
            .hasMessage("Seul un prestataire peut publier un service");
        assertThat(services.enregistres()).isEmpty();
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
        return commande(prestataireId, new BigDecimal("15000"));
    }

    private static Command commande(UUID prestataireId, BigDecimal tarif) {
        return new Command(prestataireId, CategorieService.PLOMBERIE, "Réparation de fuite",
            "Intervention sous 24 h", tarif);
    }
}
