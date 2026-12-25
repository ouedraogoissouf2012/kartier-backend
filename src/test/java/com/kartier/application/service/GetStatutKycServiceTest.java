package com.kartier.application.service;

import com.kartier.application.fake.InMemoryDossierKycStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.kyc.TypeDocumentKyc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Statut KYC du prestataire connecté (#8), affiché par le web et le mobile (kartier-frontend#9, kartier-mobile#12). */
class GetStatutKycServiceTest {

    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000003");

    private InMemoryUserStore users;
    private InMemoryDossierKycStore dossiers;
    private GetStatutKycService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        dossiers = new InMemoryDossierKycStore();
        service = new GetStatutKycService(users, dossiers);
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));
        users.existe(Utilisateurs.client(CLIENT));
    }

    @Test
    @DisplayName("prestataire qui n'a rien soumis : NOT_SUBMITTED")
    void rienSoumis() {
        DossierKyc dossier = service.execute(PRESTATAIRE);

        assertThat(dossier.getStatut()).isEqualTo(StatutKyc.NOT_SUBMITTED);
        assertThat(dossier.getPrestataireId()).isEqualTo(PRESTATAIRE);
    }

    @Test
    @DisplayName("dossier refusé : renvoyé avec son motif, pour que le prestataire corrige sa pièce")
    void dossierRefuse() {
        DossierKyc refuse = DossierKyc.builder()
            .prestataireId(PRESTATAIRE)
            .statut(StatutKyc.REJECTED)
            .cleDocument("3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f")
            .typeDocument(TypeDocumentKyc.JPEG)
            .soumisLe(LocalDateTime.of(2026, 12, 20, 9, 0))
            .decideLe(LocalDateTime.of(2026, 12, 21, 9, 0))
            .decidePar(UUID.randomUUID())
            .motifRefus("Photo floue")
            .build();
        dossiers.existe(refuse);

        assertThat(service.execute(PRESTATAIRE)).isSameAs(refuse);
    }

    @Test
    @DisplayName("un client, ou un compte inconnu, n'a pas de dossier KYC : refusé (403)")
    void nonPrestataireRefuse() {
        assertThatThrownBy(() -> service.execute(CLIENT))
            .isInstanceOf(AccesKycRefuseException.class)
            .hasMessage("Seul un prestataire a un dossier de vérification d'identité");
        assertThatThrownBy(() -> service.execute(UUID.randomUUID()))
            .isInstanceOf(AccesKycRefuseException.class);
    }
}
