package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.matching.CriteresMatching;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository.NombreParPrestataire;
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

/** Collaborations réussies d'un client avec plusieurs prestataires (#13) : un comptage groupé, en une requête. */
@ExtendWith(MockitoExtension.class)
class CollaborationsPersistenceAdapterTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID A = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID B = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID INCONNU = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");

    @Mock
    private DemandeJpaRepository demandes;

    @InjectMocks
    private CollaborationsPersistenceAdapter adapter;

    @Test
    @DisplayName("demandes TERMINEE de ce client, note minimale 3 : chaque compte rattaché à son prestataire, zéro sans ligne")
    void chaqueCompteASonPrestataire() {
        Set<UUID> prestataires = new LinkedHashSet<>(List.of(A, B, INCONNU));
        when(demandes.compterCollaborationsReussies(CLIENT, prestataires, StatutDemande.TERMINEE,
            (short) CriteresMatching.NOTE_SATISFAISANTE_MIN)).thenReturn(List.of(ligne(B, 3), ligne(A, 1)));

        assertThat(adapter.compterReussies(CLIENT, prestataires)).containsExactly(
            entry(A, 1L),
            entry(B, 3L),
            entry(INCONNU, 0L));

        verify(demandes).compterCollaborationsReussies(CLIENT, prestataires, StatutDemande.TERMINEE, (short) 3);
        verifyNoMoreInteractions(demandes);
    }

    @Test
    @DisplayName("lot vide : aucune requête, aucune entrée")
    void lotVide() {
        assertThat(adapter.compterReussies(CLIENT, Set.of())).isEmpty();

        verifyNoMoreInteractions(demandes);
    }

    private static NombreParPrestataire ligne(UUID prestataire, long nombre) {
        return new NombreParPrestataire() {
            @Override
            public UUID getPrestataireId() {
                return prestataire;
            }

            @Override
            public long getNombre() {
                return nombre;
            }
        };
    }
}
