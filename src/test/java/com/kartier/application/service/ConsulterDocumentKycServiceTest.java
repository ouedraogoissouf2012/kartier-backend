package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDossierKycStore;
import com.kartier.application.fake.InMemoryStockageDocument;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.PiecesIdentite;
import com.kartier.application.fake.RecordingJournalAccesKyc;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.ConsulterDocumentKycUseCase.Query;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.exception.DossierKycIntrouvableException;
import com.kartier.domain.model.kyc.DocumentKyc;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Lecture d'une pièce d'identité (#8) : réservée à un administrateur actif, chaque lecture est journalisée ;
 * personne d'autre, pas même le prestataire concerné, ne relit le document par l'API.
 */
class ConsulterDocumentKycServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID AUTRE_PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000022");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";

    private InMemoryUserStore users;
    private InMemoryDossierKycStore dossiers;
    private InMemoryStockageDocument stockage;
    private RecordingJournalAccesKyc journal;
    private ConsulterDocumentKycService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        dossiers = new InMemoryDossierKycStore();
        stockage = new InMemoryStockageDocument();
        journal = new RecordingJournalAccesKyc();
        service = new ConsulterDocumentKycService(users, dossiers, stockage, journal);
        users.existe(Utilisateurs.admin(ADMIN));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.prestataire(AUTRE_PRESTATAIRE));
        users.existe(Utilisateurs.client(CLIENT));
    }

    @ParameterizedTest(name = "dossier {0}")
    @EnumSource(value = StatutKyc.class, names = {"PENDING", "APPROVED", "REJECTED"})
    @DisplayName("un administrateur lit le document d'un dossier, quel que soit son statut ; la lecture est journalisée")
    void lectureParUnAdministrateur(StatutKyc statut) {
        byte[] contenu = PiecesIdentite.pdf();
        dossiers.existe(dossier(statut));
        stockage.existe(CLE, contenu);

        DocumentKyc document = service.execute(new Query(ADMIN, PRESTATAIRE));

        assertThat(document.contenu()).isEqualTo(contenu);
        assertThat(document.type()).isEqualTo(TypeDocumentKyc.PDF);
        assertThat(stockage.lectures()).containsExactly(CLE);
        assertThat(journal.consultations()).containsExactly(new RecordingJournalAccesKyc.Consultation(ADMIN, PRESTATAIRE));
    }

    @Test
    @DisplayName("le prestataire lui-même ne relit pas sa pièce : refusé (403), rien n'est lu")
    void prestataireConcerneRefuse() {
        dossiers.existe(dossier(StatutKyc.PENDING));
        stockage.existe(CLE, PiecesIdentite.pdf());

        assertThatThrownBy(() -> service.execute(new Query(PRESTATAIRE, PRESTATAIRE)))
            .isInstanceOf(AccesKycRefuseException.class)
            .hasMessage("Réservé aux administrateurs");
        assertRienNEstLu();
    }

    @Test
    @DisplayName("un tiers (autre prestataire, client, compte inconnu) : refusé (403), rien n'est lu")
    void tiersRefuse() {
        dossiers.existe(dossier(StatutKyc.PENDING));
        stockage.existe(CLE, PiecesIdentite.pdf());

        assertThatThrownBy(() -> service.execute(new Query(AUTRE_PRESTATAIRE, PRESTATAIRE)))
            .isInstanceOf(AccesKycRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Query(CLIENT, PRESTATAIRE)))
            .isInstanceOf(AccesKycRefuseException.class);
        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), PRESTATAIRE)))
            .isInstanceOf(AccesKycRefuseException.class);
        assertRienNEstLu();
    }

    @Test
    @DisplayName("administrateur désactivé : refusé (403)")
    void adminDesactive() {
        users.existe(Utilisateurs.admin(ADMIN).toBuilder().actif(false).build());
        dossiers.existe(dossier(StatutKyc.PENDING));
        stockage.existe(CLE, PiecesIdentite.pdf());

        assertThatThrownBy(() -> service.execute(new Query(ADMIN, PRESTATAIRE)))
            .isInstanceOf(AccesKycRefuseException.class);
        assertRienNEstLu();
    }

    @Test
    @DisplayName("aucun dossier pour cet utilisateur : 404, rien n'est lu ni journalisé")
    void aucunDossier() {
        assertThatThrownBy(() -> service.execute(new Query(ADMIN, PRESTATAIRE)))
            .isInstanceOf(DossierKycIntrouvableException.class);
        assertRienNEstLu();
    }

    private void assertRienNEstLu() {
        assertThat(stockage.lectures()).isEmpty();
        assertThat(journal.consultations()).isEmpty();
    }

    private static DossierKyc dossier(StatutKyc statut) {
        boolean decide = statut != StatutKyc.PENDING;
        return DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(statut)
            .cleDocument(CLE)
            .typeDocument(TypeDocumentKyc.PDF)
            .soumisLe(LocalDateTime.of(2026, 12, 20, 9, 0))
            .decideLe(decide ? LocalDateTime.of(2026, 12, 21, 9, 0) : null)
            .decidePar(decide ? ADMIN : null)
            .motifRefus(statut == StatutKyc.REJECTED ? "Illisible" : null)
            .build();
    }
}
