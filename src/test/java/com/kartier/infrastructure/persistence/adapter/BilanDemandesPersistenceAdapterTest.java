package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.trustscore.BilanDemandes;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository.NombreParStatut;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BilanDemandesPersistenceAdapterTest {

    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");

    @Mock
    private DemandeJpaRepository demandes;

    @InjectMocks
    private BilanDemandesPersistenceAdapter adapter;

    @Test
    @DisplayName("terminées et annulées viennent chacune de leur ligne du comptage par statut ; en cours et ouvertes sont ignorées")
    void chaqueCompteurVientDeSonStatut() {
        // Un compte différent par statut : prendre la mauvaise ligne changerait le résultat.
        when(demandes.compterParStatutPourPrestataire(PRESTATAIRE)).thenReturn(List.of(
            ligne(StatutDemande.OUVERTE, 9),
            ligne(StatutDemande.EN_COURS, 7),
            ligne(StatutDemande.TERMINEE, 4),
            ligne(StatutDemande.ANNULEE, 1)));

        assertThat(adapter.loadPourPrestataire(PRESTATAIRE)).isEqualTo(new BilanDemandes(4, 1));

        verify(demandes).compterParStatutPourPrestataire(PRESTATAIRE);
        verifyNoMoreInteractions(demandes);
    }

    @Test
    @DisplayName("un statut absent du comptage (aucune demande dans ce statut) vaut zéro")
    void statutAbsentVautZero() {
        when(demandes.compterParStatutPourPrestataire(PRESTATAIRE)).thenReturn(List.of(ligne(StatutDemande.EN_COURS, 2)));

        assertThat(adapter.loadPourPrestataire(PRESTATAIRE)).isEqualTo(new BilanDemandes(0, 0));
    }

    @Test
    @DisplayName("aucune demande : zéro terminée, zéro annulée")
    void aucuneDemande() {
        when(demandes.compterParStatutPourPrestataire(PRESTATAIRE)).thenReturn(List.of());

        assertThat(adapter.loadPourPrestataire(PRESTATAIRE)).isEqualTo(new BilanDemandes(0, 0));
    }

    private static NombreParStatut ligne(StatutDemande statut, long nombre) {
        return new NombreParStatut() {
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
