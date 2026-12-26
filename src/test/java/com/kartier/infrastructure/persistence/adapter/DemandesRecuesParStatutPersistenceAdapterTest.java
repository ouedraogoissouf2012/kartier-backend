package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.statistiques.DemandesParStatut;
import com.kartier.domain.model.statistiques.FenetreStatistiques;
import com.kartier.domain.model.statistiques.PeriodeStatistiques;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository.RecuesParStatut;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DemandesRecuesParStatutPersistenceAdapterTest {

    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000027");
    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 26, 10, 0);

    @Mock
    private DemandeJpaRepository demandes;

    @InjectMocks
    private DemandesRecuesParStatutPersistenceAdapter adapter;

    @Test
    @DisplayName("une requête : prestataire, bornes de la fenêtre et statut ACCEPTE des devis ; chaque ligne devient une ligne du relevé")
    void lignes() {
        FenetreStatistiques fenetre = FenetreStatistiques.finissantA(PeriodeStatistiques.SEPT_JOURS, FIN);
        when(demandes.compterRecuesParStatut(PRESTATAIRE, FIN.minusDays(7), FIN, StatutDevis.ACCEPTE)).thenReturn(List.of(
            ligne(StatutDemande.TERMINEE, 4, 120_000),
            ligne(StatutDemande.OUVERTE, 9, 0)));

        assertThat(adapter.loadPourPrestataire(PRESTATAIRE, fenetre)).containsExactly(
            new DemandesParStatut(StatutDemande.TERMINEE, 4, 120_000),
            new DemandesParStatut(StatutDemande.OUVERTE, 9, 0));

        verify(demandes).compterRecuesParStatut(PRESTATAIRE, FIN.minusDays(7), FIN, StatutDevis.ACCEPTE);
        verifyNoMoreInteractions(demandes);
    }

    @Test
    @DisplayName("tout : borne basse absente (null), la fin est transmise")
    void toutSansBorneBasse() {
        when(demandes.compterRecuesParStatut(PRESTATAIRE, null, FIN, StatutDevis.ACCEPTE)).thenReturn(List.of());

        assertThat(adapter.loadPourPrestataire(PRESTATAIRE, FenetreStatistiques.finissantA(PeriodeStatistiques.TOUT, FIN)))
            .isEmpty();

        verify(demandes).compterRecuesParStatut(PRESTATAIRE, null, FIN, StatutDevis.ACCEPTE);
    }

    private static RecuesParStatut ligne(StatutDemande statut, long nombre, long montant) {
        return new RecuesParStatut() {
            @Override
            public StatutDemande getStatut() {
                return statut;
            }

            @Override
            public long getNombre() {
                return nombre;
            }

            @Override
            public long getMontantDevisAcceptesXof() {
                return montant;
            }
        };
    }
}
