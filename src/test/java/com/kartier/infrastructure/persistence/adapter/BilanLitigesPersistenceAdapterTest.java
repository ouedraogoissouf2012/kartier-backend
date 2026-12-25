package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.trustscore.BilanLitiges;
import com.kartier.infrastructure.persistence.repository.LitigeJpaRepository;
import com.kartier.infrastructure.persistence.repository.LitigeJpaRepository.BilanLitigesParPrestataire;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Bilan des litiges de plusieurs prestataires (recherche classée, #13) : une requête groupée, quel que soit leur nombre. */
@ExtendWith(MockitoExtension.class)
class BilanLitigesPersistenceAdapterTest {

    private static final UUID A = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID B = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID SANS_PRESTATION = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000003");
    private static final LocalDateTime LIMITE = LocalDateTime.of(2026, 12, 18, 9, 0);

    @Mock
    private LitigeJpaRepository litiges;

    @InjectMocks
    private BilanLitigesPersistenceAdapter adapter;

    @Test
    @DisplayName("lot : une seule requête, à la limite donnée ; chaque bilan rattaché à son prestataire ; zéro sans ligne")
    void lotUneRequete() {
        Set<UUID> prestataires = new LinkedHashSet<>(List.of(A, B, SANS_PRESTATION));
        when(litiges.bilanPourPrestataires(prestataires, LIMITE)).thenReturn(List.of(ligne(B, 4, 400), ligne(A, 7, 160)));

        assertThat(adapter.loadPourPrestataires(prestataires, LIMITE)).containsExactly(
            entry(A, new BilanLitiges(7, 160)),
            entry(B, new BilanLitiges(4, 400)),
            entry(SANS_PRESTATION, new BilanLitiges(0, 0)));

        verify(litiges).bilanPourPrestataires(prestataires, LIMITE);
        verifyNoMoreInteractions(litiges);
    }

    @Test
    @DisplayName("lot vide : aucune requête, aucune entrée")
    void lotVide() {
        assertThat(adapter.loadPourPrestataires(Set.of(), LIMITE)).isEmpty();

        verifyNoMoreInteractions(litiges);
    }

    private static BilanLitigesParPrestataire ligne(UUID prestataire, long prestations, long pertes) {
        return new BilanLitigesParPrestataire() {
            @Override
            public UUID getPrestataireId() {
                return prestataire;
            }

            @Override
            public long getPrestations() {
                return prestations;
            }

            @Override
            public long getPertes() {
                return pertes;
            }
        };
    }
}
