package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.persistence.entity.DemandeEntity;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Chargement verrouillé d'une demande (#7) : deux notes soumises en même temps sur la même demande s'exécutent
 * l'une après l'autre, si bien que la seconde voit la première et révèle les deux.
 */
@ExtendWith(MockitoExtension.class)
class DemandePersistenceAdapterTest {

    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final LocalDateTime CLOTURE = LocalDateTime.of(2026, 12, 20, 10, 0);

    @Mock
    private DemandeJpaRepository demandes;

    @Mock
    private UserJpaRepository users;

    @InjectMocks
    private DemandePersistenceAdapter adapter;

    @Test
    @DisplayName("chargerEtVerrouiller : lit la demande par la requête verrouillante, jamais par la lecture simple")
    void parLaRequeteVerrouillante() {
        when(demandes.findVerrouilleeById(DEMANDE)).thenReturn(Optional.of(DemandeEntity.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(StatutDemande.TERMINEE)
            .createdAt(CLOTURE.minusDays(2))
            .updatedAt(CLOTURE)
            .build()));

        Demande demande = adapter.chargerEtVerrouiller(DEMANDE).orElseThrow();

        assertThat(demande.getId()).isEqualTo(DEMANDE);
        assertThat(demande.getClientId()).isEqualTo(CLIENT);
        assertThat(demande.getPrestataireId()).isEqualTo(PRESTATAIRE);
        assertThat(demande.getStatut()).isEqualTo(StatutDemande.TERMINEE);
        assertThat(demande.getUpdatedAt()).isEqualTo(CLOTURE);
        verify(demandes).findVerrouilleeById(DEMANDE);
        verify(demandes, never()).findById(any());
    }

    @Test
    @DisplayName("chargerEtVerrouiller : demande absente, résultat vide")
    void absente() {
        when(demandes.findVerrouilleeById(DEMANDE)).thenReturn(Optional.empty());

        assertThat(adapter.chargerEtVerrouiller(DEMANDE)).isEmpty();
    }

    @Test
    @DisplayName("la requête verrouillante pose un verrou d'écriture pessimiste (SELECT … FOR UPDATE) sur la seule demande visée")
    void verrouPessimiste() throws NoSuchMethodException {
        Method requete = DemandeJpaRepository.class.getMethod("findVerrouilleeById", UUID.class);

        assertThat(requete.getAnnotation(Lock.class)).isNotNull();
        assertThat(requete.getAnnotation(Lock.class).value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(requete.getAnnotation(Query.class).value().replaceAll("\\s+", " ").strip())
            .isEqualTo("SELECT d FROM DemandeEntity d WHERE d.id = :id");
    }
}
