package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.infrastructure.persistence.entity.DemandeEntity;
import com.kartier.infrastructure.persistence.repository.DemandeAvecNoms;
import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Adapter des demandes : chaque lecture passe par une requête qui rend la demande et les noms de ses participants
 * ({@link DemandeJpaRepository#AVEC_NOMS}, #31), le chargement verrouillé (#7) par la seule requête verrouillante, et
 * l'enregistrement ne relit aucun compte. L'adapter ne dépend que de {@link DemandeJpaRepository} : il ne peut plus lire un
 * compte à part. Le nombre d'instructions réellement exécutées est mesuré par {@code DemandePersistenceAdapterIT}.
 */
@ExtendWith(MockitoExtension.class)
class DemandePersistenceAdapterTest {

    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final LocalDateTime CLOTURE = LocalDateTime.of(2026, 12, 20, 10, 0);

    @Mock
    private DemandeJpaRepository demandes;

    @InjectMocks
    private DemandePersistenceAdapter adapter;

    @Test
    @DisplayName("chargerEtVerrouiller : lit la demande et ses noms par la requête verrouillante, jamais par une lecture simple")
    void parLaRequeteVerrouillante() {
        when(demandes.findVerrouilleeAvecNomsById(DEMANDE))
            .thenReturn(Optional.of(new DemandeAvecNoms(terminee(), "Awa Kouassi", "Yao Plombier")));

        Demande demande = adapter.chargerEtVerrouiller(DEMANDE).orElseThrow();

        assertThat(demande).usingRecursiveComparison().isEqualTo(attendue("Awa Kouassi", "Yao Plombier"));
        verify(demandes).findVerrouilleeAvecNomsById(DEMANDE);
        verifyNoMoreInteractions(demandes);
    }

    @Test
    @DisplayName("chargerEtVerrouiller : demande absente, résultat vide")
    void absente() {
        when(demandes.findVerrouilleeAvecNomsById(DEMANDE)).thenReturn(Optional.empty());

        assertThat(adapter.chargerEtVerrouiller(DEMANDE)).isEmpty();
    }

    @Test
    @DisplayName("la requête verrouillante pose un verrou d'écriture pessimiste (SELECT … FOR UPDATE) sur la seule demande visée")
    void verrouPessimiste() throws NoSuchMethodException {
        Method requete = DemandeJpaRepository.class.getMethod("findVerrouilleeAvecNomsById", UUID.class);

        assertThat(requete.getAnnotation(Lock.class)).isNotNull();
        assertThat(requete.getAnnotation(Lock.class).value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(requete.getAnnotation(Query.class).value()).isEqualTo(DemandeJpaRepository.AVEC_NOMS + "WHERE d.id = :id");
    }

    @Test
    @DisplayName("sélection commune : la demande seule dans FROM, les noms par sous-requêtes ; aucune jointure, qui ferait verrouiller après la lecture")
    void nomsParSousRequetes() {
        String jpql = DemandeJpaRepository.AVEC_NOMS.replaceAll("\\s+", " ").strip();

        assertThat(jpql).doesNotContainIgnoringCase("JOIN");
        assertThat(jpql).endsWith(") FROM DemandeEntity d");
        assertThat(jpql).contains("(SELECT c.nom FROM UserEntity c WHERE c.id = d.clientId)");
        assertThat(jpql).contains("(SELECT p.nom FROM UserEntity p WHERE p.id = d.prestataireId)");
    }

    @Test
    @DisplayName("findById : la demande et ses noms, par la requête qui lit les noms")
    void parIdentifiant() {
        when(demandes.findAvecNomsById(DEMANDE))
            .thenReturn(Optional.of(new DemandeAvecNoms(terminee(), "Awa Kouassi", "Yao Plombier")));

        assertThat(adapter.findById(DEMANDE)).get().usingRecursiveComparison()
            .isEqualTo(attendue("Awa Kouassi", "Yao Plombier"));
        verify(demandes).findAvecNomsById(DEMANDE);
        verifyNoMoreInteractions(demandes);
    }

    @Test
    @DisplayName("demandes d'un client : une seule requête, l'ordre du dépôt et les noms de chaque demande conservés")
    void parClient() {
        DemandeEntity autre = terminee();
        autre.setId(UUID.fromString("dddddddd-0000-0000-0000-000000000005"));
        autre.setPrestataireId(null);
        when(demandes.findAvecNomsByClientId(CLIENT)).thenReturn(List.of(
            new DemandeAvecNoms(terminee(), "Awa Kouassi", "Yao Plombier"),
            new DemandeAvecNoms(autre, "Awa Kouassi", null)));

        List<Demande> lues = adapter.findByClientId(CLIENT);

        assertThat(lues).extracting(Demande::getId).containsExactly(DEMANDE, autre.getId());
        assertThat(lues).extracting(Demande::getPrestataireNom).containsExactly("Yao Plombier", null);
        assertThat(lues).extracting(Demande::getClientNom).containsOnly("Awa Kouassi");
        verify(demandes).findAvecNomsByClientId(CLIENT);
        verifyNoMoreInteractions(demandes);
    }

    @Test
    @DisplayName("demandes reçues par un prestataire : une seule requête, les noms de chaque demande conservés")
    void parPrestataire() {
        when(demandes.findAvecNomsByPrestataireId(PRESTATAIRE))
            .thenReturn(List.of(new DemandeAvecNoms(terminee(), "Awa Kouassi", "Yao Plombier")));

        assertThat(adapter.findByPrestataireId(PRESTATAIRE)).singleElement().usingRecursiveComparison()
            .isEqualTo(attendue("Awa Kouassi", "Yao Plombier"));
        verify(demandes).findAvecNomsByPrestataireId(PRESTATAIRE);
        verifyNoMoreInteractions(demandes);
    }

    @Test
    @DisplayName("save : enregistre chaque colonne et rend les noms de la demande reçue, sans autre lecture")
    void enregistrer() {
        Demande aEnregistrer = attendue("Awa Kouassi", "Yao Plombier");
        when(demandes.save(any())).thenAnswer(appel -> appel.getArgument(0));

        Demande enregistree = adapter.save(aEnregistrer);

        ArgumentCaptor<DemandeEntity> entite = ArgumentCaptor.forClass(DemandeEntity.class);
        verify(demandes).save(entite.capture());
        verifyNoMoreInteractions(demandes);
        assertThat(entite.getValue()).usingRecursiveComparison().ignoringFields("createdAt", "updatedAt")
            .isEqualTo(terminee());
        assertThat(enregistree.getClientNom()).isEqualTo("Awa Kouassi");
        assertThat(enregistree.getPrestataireNom()).isEqualTo("Yao Plombier");
        assertThat(enregistree.getId()).isEqualTo(DEMANDE);
    }

    private static DemandeEntity terminee() {
        return DemandeEntity.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .description("L'eau coule depuis ce matin")
            .adresse("Cocody, Abidjan")
            .latitude(5.35)
            .longitude(-3.98)
            .statut(StatutDemande.TERMINEE)
            .createdAt(CLOTURE.minusDays(2))
            .updatedAt(CLOTURE)
            .build();
    }

    private static Demande attendue(String clientNom, String prestataireNom) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .clientNom(clientNom)
            .prestataireId(PRESTATAIRE)
            .prestataireNom(prestataireNom)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .description("L'eau coule depuis ce matin")
            .adresse("Cocody, Abidjan")
            .latitude(5.35)
            .longitude(-3.98)
            .statut(StatutDemande.TERMINEE)
            .createdAt(CLOTURE.minusDays(2))
            .updatedAt(CLOTURE)
            .build();
    }
}
