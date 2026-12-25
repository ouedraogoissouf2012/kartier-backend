package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.matching.ActiviteDemandes;
import com.kartier.domain.model.trustscore.BilanDemandes;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository.NombreParPrestataireEtStatut;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Activité de plusieurs prestataires (#13) : un comptage groupé par prestataire et par statut, en une requête. */
@ExtendWith(MockitoExtension.class)
class ActiviteDemandesPersistenceAdapterTest {

    private static final UUID A = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID B = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID SANS_DEMANDE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");

    @Mock
    private DemandeJpaRepository demandes;

    @InjectMocks
    private ActiviteDemandesPersistenceAdapter adapter;

    @Test
    @DisplayName("chaque compteur vient de la ligne de son prestataire et de son statut ; ouvertes ignorées ; zéro sans ligne")
    void chaqueCompteurASaPlace() {
        Set<UUID> prestataires = new LinkedHashSet<>(List.of(A, B, SANS_DEMANDE));
        // Un compte différent par prestataire et par statut : une ligne rattachée au mauvais prestataire ou au mauvais
        // statut changerait le résultat.
        when(demandes.compterParStatutPourPrestataires(prestataires)).thenReturn(List.of(
            ligne(B, StatutDemande.EN_COURS, 7),
            ligne(A, StatutDemande.OUVERTE, 9),
            ligne(A, StatutDemande.TERMINEE, 4),
            ligne(B, StatutDemande.TERMINEE, 11),
            ligne(A, StatutDemande.EN_COURS, 2),
            ligne(A, StatutDemande.ANNULEE, 1),
            ligne(B, StatutDemande.ANNULEE, 5)));

        assertThat(adapter.loadPourPrestataires(prestataires)).containsExactly(
            entry(A, new ActiviteDemandes(new BilanDemandes(4, 1), 2)),
            entry(B, new ActiviteDemandes(new BilanDemandes(11, 5), 7)),
            entry(SANS_DEMANDE, ActiviteDemandes.AUCUNE));

        verify(demandes).compterParStatutPourPrestataires(prestataires);
        verifyNoMoreInteractions(demandes);
    }

    @Test
    @DisplayName("lot vide : aucune requête, aucune entrée")
    void lotVide() {
        assertThat(adapter.loadPourPrestataires(Set.of())).isEmpty();

        verifyNoMoreInteractions(demandes);
    }

    private static NombreParPrestataireEtStatut ligne(UUID prestataire, StatutDemande statut, long nombre) {
        return new NombreParPrestataireEtStatut() {
            @Override
            public UUID getPrestataireId() {
                return prestataire;
            }

            @Override
            public StatutDemande getStatut() {
                return statut;
            }

            @Override
            public long getNombre() {
                return nombre;
            }
        };
    }
}
