package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDossierKycStore;
import com.kartier.application.fake.InMemoryStockageDocument;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.PiecesIdentite;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.SoumettreKycUseCase.Command;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.exception.DocumentKycInvalideException;
import com.kartier.domain.exception.DocumentKycTropVolumineuxException;
import com.kartier.domain.model.kyc.DocumentKyc;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Soumission d'une pièce d'identité par un prestataire (#8) : qui soumet, quand, quel contenu ; le document est
 * stocké sous une clé attribuée par le stockage, l'ancien document d'une resoumission est supprimé une fois la
 * nouvelle soumission enregistrée. Les règles de transition sont détaillées dans {@code DossierKycTest}.
 */
class SoumettreKycServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final String ANCIENNE_CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 24, 10, 0);

    private InMemoryUserStore users;
    private InMemoryDossierKycStore dossiers;
    private InMemoryStockageDocument stockage;
    private SoumettreKycService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        dossiers = new InMemoryDossierKycStore();
        stockage = new InMemoryStockageDocument();
        Clock horloge = Clock.fixed(MAINTENANT.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new SoumettreKycService(users, dossiers, dossiers, stockage, horloge);
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.admin(ADMIN));
    }

    @Test
    @DisplayName("première soumission : contenu stocké tel quel sous la clé du stockage, dossier PENDING daté par l'horloge")
    void premiereSoumission() {
        byte[] contenu = PiecesIdentite.png();

        DossierKyc soumis = service.execute(new Command(PRESTATAIRE, contenu));

        assertThat(stockage.enregistrements()).singleElement().satisfies(cle -> {
            assertThat(stockage.contenu(cle)).isEqualTo(contenu);
            assertThat(soumis.getCleDocument()).isEqualTo(cle);
        });
        assertThat(soumis.getPrestataireId()).isEqualTo(PRESTATAIRE);
        assertThat(soumis.getStatut()).isEqualTo(StatutKyc.PENDING);
        assertThat(soumis.getTypeDocument()).isEqualTo(TypeDocumentKyc.PNG);
        assertThat(soumis.getSoumisLe()).isEqualTo(MAINTENANT);
        assertThat(dossiers.enregistrements()).containsExactly(soumis);
        assertThat(stockage.suppressions()).isEmpty();
    }

    @Test
    @DisplayName("le type enregistré est celui des octets (PDF), quel que soit le fichier d'origine")
    void typeDesOctets() {
        assertThat(service.execute(new Command(PRESTATAIRE, PiecesIdentite.pdf())).getTypeDocument())
            .isEqualTo(TypeDocumentKyc.PDF);
    }

    @Test
    @DisplayName("resoumission après refus : nouveau document sous une nouvelle clé, l'ancien est supprimé après l'enregistrement")
    void resoumissionApresRefus() {
        dossiers.existe(dossier(StatutKyc.REJECTED));
        stockage.existe(ANCIENNE_CLE, PiecesIdentite.jpeg());

        DossierKyc resoumis = service.execute(new Command(PRESTATAIRE, PiecesIdentite.pdf()));

        String nouvelleCle = stockage.enregistrements().get(0);
        assertThat(nouvelleCle).isNotEqualTo(ANCIENNE_CLE);
        assertThat(resoumis.getCleDocument()).isEqualTo(nouvelleCle);
        assertThat(resoumis.getStatut()).isEqualTo(StatutKyc.PENDING);
        assertThat(resoumis.getMotifRefus()).isNull();
        assertThat(dossiers.findByPrestataireId(PRESTATAIRE)).contains(resoumis);
        assertThat(stockage.suppressions()).containsExactly(ANCIENNE_CLE);
        assertThat(stockage.contient(nouvelleCle)).isTrue();
    }

    @ParameterizedTest(name = "dossier {0}")
    @EnumSource(value = StatutKyc.class, names = {"PENDING", "APPROVED"})
    @DisplayName("pendant l'examen ou après validation : refusée (409) avant d'écrire le moindre fichier")
    void soumissionImpossible(StatutKyc statut) {
        DossierKyc existant = dossier(statut);
        dossiers.existe(existant);

        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, PiecesIdentite.png())))
            .isInstanceOf(ConflitKycException.class);
        assertRienNEstEcrit();
        assertThat(dossiers.findByPrestataireId(PRESTATAIRE)).contains(existant);
    }

    @Test
    @DisplayName("l'état est contrôlé avant le contenu : un dossier en examen répond 409 même à une pièce invalide")
    void etatAvantContenu() {
        dossiers.existe(dossier(StatutKyc.PENDING));

        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, PiecesIdentite.executable())))
            .isInstanceOf(ConflitKycException.class);
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("un client ne soumet pas de pièce : refusé (403), rien n'est écrit")
    void clientRefuse() {
        assertThatThrownBy(() -> service.execute(new Command(CLIENT, PiecesIdentite.png())))
            .isInstanceOf(AccesKycRefuseException.class)
            .hasMessage("Seul un prestataire peut soumettre une pièce d'identité");
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("un administrateur ne soumet pas de pièce : refusé (403)")
    void adminRefuse() {
        assertThatThrownBy(() -> service.execute(new Command(ADMIN, PiecesIdentite.png())))
            .isInstanceOf(AccesKycRefuseException.class);
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("compte inconnu (jeton d'un compte supprimé) : même refus qu'un non-prestataire")
    void compteInconnu() {
        assertThatThrownBy(() -> service.execute(new Command(UUID.randomUUID(), PiecesIdentite.png())))
            .isInstanceOf(AccesKycRefuseException.class)
            .hasMessage("Seul un prestataire peut soumettre une pièce d'identité");
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("prestataire désactivé (jeton encore valide, #29) : refusé (403)")
    void prestataireDesactive() {
        users.existe(Utilisateurs.prestataire(PRESTATAIRE).toBuilder().actif(false).build());

        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, PiecesIdentite.png())))
            .isInstanceOf(AccesKycRefuseException.class)
            .hasMessage("Compte désactivé");
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("exécutable déguisé : refusé (400) sans rien stocker")
    void executableRefuse() {
        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, PiecesIdentite.executable())))
            .isExactlyInstanceOf(DocumentKycInvalideException.class);
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("fichier vide : refusé (400) sans rien stocker")
    void fichierVide() {
        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, new byte[0])))
            .isExactlyInstanceOf(DocumentKycInvalideException.class)
            .hasMessage("Le document est vide");
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("fichier de plus de 5 Mio : refusé (413) sans rien stocker")
    void fichierTropGros() {
        byte[] tropGros = PiecesIdentite.png((int) DocumentKyc.TAILLE_MAX_OCTETS + 1);

        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, tropGros)))
            .isInstanceOf(DocumentKycTropVolumineuxException.class);
        assertRienNEstEcrit();
    }

    @Test
    @DisplayName("modification concurrente du dossier : l'erreur remonte (la transaction annule le nouveau fichier) et l'ancien document est gardé")
    void modificationConcurrente() {
        dossiers.existe(dossier(StatutKyc.REJECTED));
        stockage.existe(ANCIENNE_CLE, PiecesIdentite.jpeg());
        dossiers.echouerAuProchainEnregistrement(new ConflitKycException("le dossier vient d'être modifié"));

        assertThatThrownBy(() -> service.execute(new Command(PRESTATAIRE, PiecesIdentite.pdf())))
            .isInstanceOf(ConflitKycException.class);
        assertThat(stockage.suppressions()).isEmpty();
        assertThat(stockage.contient(ANCIENNE_CLE)).isTrue();
    }

    private void assertRienNEstEcrit() {
        assertThat(stockage.enregistrements()).isEmpty();
        assertThat(stockage.suppressions()).isEmpty();
        assertThat(dossiers.enregistrements()).isEmpty();
    }

    private static DossierKyc dossier(StatutKyc statut) {
        boolean decide = statut == StatutKyc.APPROVED || statut == StatutKyc.REJECTED;
        return DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(statut)
            .cleDocument(ANCIENNE_CLE)
            .typeDocument(TypeDocumentKyc.JPEG)
            .soumisLe(MAINTENANT.minusDays(3))
            .decideLe(decide ? MAINTENANT.minusDays(2) : null)
            .decidePar(decide ? ADMIN : null)
            .motifRefus(statut == StatutKyc.REJECTED ? "Photo floue" : null)
            .build();
    }
}
