package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.support.AvecPostgresReel;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lectures des demandes sur PostgreSQL réel (#31) : chacune rend la demande <b>et</b> les noms de ses deux participants en
 * <b>une seule instruction SQL</b>, quel que soit le nombre de demandes et d'interlocuteurs ; l'enregistrement ne relit
 * aucun compte. Avant #31, chaque demande lue déclenchait une lecture par participant (N+1 sur les listes, deux lectures de
 * plus à chaque chargement, position GPS comprise, #63).
 *
 * <p>Le nombre d'instructions est celui que Hibernate prépare ({@link Statistics#getPrepareStatementCount()}), dans une
 * transaction comme celle d'un use case. Chaque interlocuteur est distinct : le cache de premier niveau ne masque rien.
 */
@DataJpaTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DemandePersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DemandePersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T = LocalDateTime.of(2026, 11, 2, 9, 30, 0, 123_456_000);

    /** SQLSTATE de PostgreSQL : verrou indisponible ({@code NOWAIT}). */
    private static final String VERROU_INDISPONIBLE = "55P03";

    @Autowired
    private DemandePersistenceAdapter demandes;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private TransactionTemplate transaction;
    private TransactionTemplate lectureSeule;

    @BeforeEach
    void transactions() {
        transaction = new TransactionTemplate(transactionManager);
        lectureSeule = new TransactionTemplate(transactionManager);
        lectureSeule.setReadOnly(true);
    }

    @Test
    @DisplayName("demandes d'un client : une instruction, avec 1 comme avec 5 demandes ; nom du client et de chaque prestataire, null sans prestataire")
    void parClient() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        List<Demande> attendues = new ArrayList<>();
        attendues.add(0, demande(client, compte("PRESTATAIRE", "Yao Plombier"), 1));

        Mesure<List<Demande>> une = mesurer(() -> demandes.findByClientId(client.id(), Pagination.premiere()).elements());

        attendues.add(0, demande(client, compte("PRESTATAIRE", "Koffi Électricien"), 2));
        attendues.add(0, demande(client, null, 3));
        attendues.add(0, demande(client, compte("PRESTATAIRE", "Adjoua Jardinière"), 4));
        attendues.add(0, demande(client, compte("PRESTATAIRE", "Bamba Peintre"), 5));
        Mesure<List<Demande>> cinq = mesurer(() -> demandes.findByClientId(client.id(), Pagination.premiere()).elements());

        assertThat(une.instructions()).isEqualTo(1);
        assertThat(cinq.instructions()).as("une seule instruction pour 5 demandes et 4 prestataires").isEqualTo(1);
        assertThat(cinq.resultat()).usingRecursiveFieldByFieldElementComparator().containsExactlyElementsOf(attendues);
        assertThat(cinq.resultat().get(2).getPrestataireNom()).as("demande adressée à personne").isNull();
    }

    @Test
    @DisplayName("demandes reçues par un prestataire : une instruction, avec 1 comme avec 4 demandes ; nom de chaque client")
    void parPrestataire() {
        Compte prestataire = compte("PRESTATAIRE", "Yao Plombier");
        List<Demande> attendues = new ArrayList<>();
        attendues.add(0, demande(compte("CLIENT", "Awa Kouassi"), prestataire, 1));

        Mesure<List<Demande>> une = mesurer(() -> demandes.findByPrestataireId(prestataire.id(), Pagination.premiere()).elements());

        attendues.add(0, demande(compte("CLIENT", "Moussa Traoré"), prestataire, 2));
        attendues.add(0, demande(compte("CLIENT", "Fanta Diabaté"), prestataire, 3));
        attendues.add(0, demande(compte("CLIENT", "Éric N'Guessan"), prestataire, 4));
        Mesure<List<Demande>> quatre = mesurer(() -> demandes.findByPrestataireId(prestataire.id(), Pagination.premiere())
            .elements());

        assertThat(une.instructions()).isEqualTo(1);
        assertThat(quatre.instructions()).as("une seule instruction pour 4 demandes et 4 clients").isEqualTo(1);
        assertThat(quatre.resultat()).usingRecursiveFieldByFieldElementComparator().containsExactlyElementsOf(attendues);
    }

    @Test
    @DisplayName("demandes d'un client par pages (#32) : dates égales ; en suivant les curseurs, chaque demande une fois, dans l'ordre "
        + "(date, identifiant) décroissant de PostgreSQL ; une instruction par page ; jamais celles d'un autre client")
    void parClientParPages() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        demande(client, compte("PRESTATAIRE", "Yao Plombier"), 1);
        for (int i = 0; i < 3; i++) {
            demande(client, compte("PRESTATAIRE", "Prestataire " + i), 2);
        }
        demande(client, null, 3);
        demande(compte("CLIENT", "Autre client"), compte("PRESTATAIRE", "Autre"), 2);
        List<UUID> oracle = jdbc.queryForList(
            "SELECT id FROM demandes WHERE client_id = ? ORDER BY created_at DESC, id DESC", UUID.class, client.id());

        List<Mesure<Tranche<Demande>>> pages = parcourir(2, pagination -> demandes.findByClientId(client.id(), pagination));

        assertThat(pages).extracting(page -> page.resultat().elements().size()).containsExactly(2, 2, 1);
        assertThat(pages).extracting(Mesure::instructions).containsOnly(1L);
        assertThat(pages.stream().flatMap(page -> page.resultat().elements().stream()).map(Demande::getId).toList())
            .isEqualTo(oracle);
    }

    @Test
    @DisplayName("demandes reçues par pages (#32) : dates égales ; chaque demande une fois, dans l'ordre ; une instruction par page ; "
        + "page exactement pleine : dernière")
    void parPrestataireParPages() {
        Compte prestataire = compte("PRESTATAIRE", "Yao Plombier");
        for (int i = 0; i < 4; i++) {
            demande(compte("CLIENT", "Client " + i), prestataire, i < 2 ? 1 : 2);
        }
        demande(compte("CLIENT", "Client du voisin"), compte("PRESTATAIRE", "Voisin"), 1);
        List<UUID> oracle = jdbc.queryForList(
            "SELECT id FROM demandes WHERE prestataire_id = ? ORDER BY created_at DESC, id DESC", UUID.class, prestataire.id());

        List<Mesure<Tranche<Demande>>> pages = parcourir(2, pagination -> demandes.findByPrestataireId(prestataire.id(), pagination));

        assertThat(pages).extracting(page -> page.resultat().elements().size()).containsExactly(2, 2);
        assertThat(pages).extracting(Mesure::instructions).containsOnly(1L);
        assertThat(pages.get(1).resultat().curseurSuivant()).isEmpty();
        assertThat(pages.stream().flatMap(page -> page.resultat().elements().stream()).map(Demande::getId).toList())
            .isEqualTo(oracle);
    }

    @Test
    @DisplayName("client sans demande : page vide, sans suite ; taille maximale acceptée")
    void sansDemande() {
        Compte client = compte("CLIENT", "Awa Kouassi");

        Tranche<Demande> vide = lectureSeule.execute(statut -> demandes.findByClientId(client.id(), new Pagination(100, null)));

        assertThat(vide.elements()).isEmpty();
        assertThat(vide.curseurSuivant()).isEmpty();
    }

    @Test
    @DisplayName("une demande par identifiant : une instruction, chaque champ et les deux noms ; inconnue : vide, une instruction")
    void parIdentifiant() {
        Demande attendue = demande(compte("CLIENT", "Awa Kouassi"), compte("PRESTATAIRE", "Yao Plombier"), 1);

        Mesure<Optional<Demande>> lue = mesurer(() -> demandes.findById(attendue.getId()));
        Mesure<Optional<Demande>> inconnue = mesurer(() -> demandes.findById(UUID.randomUUID()));

        assertThat(lue.instructions()).isEqualTo(1);
        assertThat(lue.resultat()).get().usingRecursiveComparison().isEqualTo(attendue);
        assertThat(inconnue.instructions()).isEqualTo(1);
        assertThat(inconnue.resultat()).isEmpty();
    }

    @Test
    @DisplayName("chargement verrouillé : une instruction, chaque champ et les deux noms ; inconnue : vide")
    void verrouilleeAvecNoms() {
        Demande attendue = demande(compte("CLIENT", "Awa Kouassi"), compte("PRESTATAIRE", "Yao Plombier"), 1);

        Mesure<Optional<Demande>> lue = mesurerEnEcriture(() -> demandes.chargerEtVerrouiller(attendue.getId()));
        Mesure<Optional<Demande>> inconnue = mesurerEnEcriture(() -> demandes.chargerEtVerrouiller(UUID.randomUUID()));

        assertThat(lue.instructions()).isEqualTo(1);
        assertThat(lue.resultat()).get().usingRecursiveComparison().isEqualTo(attendue);
        assertThat(inconnue.instructions()).isEqualTo(1);
        assertThat(inconnue.resultat()).isEmpty();
    }

    @Test
    @DisplayName("chargement verrouillé : la ligne de la demande est verrouillée, jamais celles des comptes dont les noms sont lus")
    void verrouSurLaSeuleDemande() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        Compte prestataire = compte("PRESTATAIRE", "Yao Plombier");
        Demande demande = demande(client, prestataire, 1);

        List<String> sondes = transaction.execute(statut -> {
            demandes.chargerEtVerrouiller(demande.getId()).orElseThrow();
            // Une autre connexion, sur un autre fil, tente de verrouiller sans attendre pendant que le verrou est tenu.
            return CompletableFuture.supplyAsync(() -> List.of(
                sonder("SELECT id FROM users WHERE id = ? FOR UPDATE NOWAIT", client.id()),
                sonder("SELECT id FROM users WHERE id = ? FOR UPDATE NOWAIT", prestataire.id()),
                sonder("SELECT id FROM demandes WHERE id = ? FOR UPDATE NOWAIT", demande.getId()))).join();
        });

        assertThat(sondes).containsExactly("libre", "libre", VERROU_INDISPONIBLE);
    }

    @Test
    @DisplayName("enregistrer une nouvelle demande : l'insertion seule, aucun compte relu ; les noms rendus sont ceux de la demande reçue")
    void enregistrerSansRelireLesComptes() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        Compte prestataire = compte("PRESTATAIRE", "Yao Plombier");
        Demande nouvelle = Demande.builder()
            .clientId(client.id()).clientNom(client.nom())
            .prestataireId(prestataire.id()).prestataireNom(prestataire.nom())
            .categorie(CategorieService.ELECTRICITE).titre("Prise qui chauffe").description("Salon")
            .adresse("Cocody, Angré").latitude(5.39).longitude(-3.98)
            .statut(StatutDemande.OUVERTE)
            .build();

        Mesure<Demande> enregistree = mesurerEnEcriture(() -> demandes.save(nouvelle));

        assertThat(enregistree.instructions()).as("l'INSERT, aucune lecture de compte").isEqualTo(1);
        assertThat(enregistree.resultat().getId()).isNotNull();
        assertThat(enregistree.resultat()).usingRecursiveComparison()
            .ignoringFields("id", "createdAt", "updatedAt").isEqualTo(nouvelle);
        assertThat(jdbc.queryForObject("SELECT titre FROM demandes WHERE id = ?", String.class, enregistree.resultat().getId()))
            .isEqualTo("Prise qui chauffe");
    }

    @Test
    @DisplayName("changer le statut d'une demande verrouillée : le chargement et la mise à jour, aucune autre instruction")
    void verrouillerPuisEnregistrer() {
        Demande demande = demande(compte("CLIENT", "Awa Kouassi"), compte("PRESTATAIRE", "Yao Plombier"), 1);

        Mesure<Demande> enregistree = mesurerEnEcriture(() -> {
            Demande existante = demandes.chargerEtVerrouiller(demande.getId()).orElseThrow();
            return demandes.save(existante.toBuilder().statut(StatutDemande.EN_COURS).build());
        });

        assertThat(enregistree.instructions()).as("le SELECT … FOR UPDATE et l'UPDATE").isEqualTo(2);
        assertThat(enregistree.resultat().getClientNom()).isEqualTo("Awa Kouassi");
        assertThat(enregistree.resultat().getPrestataireNom()).isEqualTo("Yao Plombier");
        assertThat(jdbc.queryForObject("SELECT statut FROM demandes WHERE id = ?", String.class, demande.getId()))
            .isEqualTo("EN_COURS");
    }

    /** {@code "libre"} si le verrou est obtenu, sinon le SQLSTATE de l'échec. */
    private String sonder(String requete, UUID id) {
        try {
            jdbc.queryForList(requete, id);
            return "libre";
        } catch (RuntimeException echec) {
            for (Throwable cause = echec; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql) {
                    return sql.getSQLState();
                }
            }
            throw echec;
        }
    }

    private <T> Mesure<T> mesurer(Supplier<T> lecture) {
        return mesurerDans(lectureSeule, lecture);
    }

    /** Toutes les pages d'une liste, en suivant les curseurs ; chacune mesurée. */
    private <T> List<Mesure<Tranche<T>>> parcourir(int taille, Function<Pagination, Tranche<T>> lecture) {
        List<Mesure<Tranche<T>>> pages = new ArrayList<>();
        Pagination pagination = new Pagination(taille, null);
        for (int garde = 0; garde < 100; garde++) {
            Pagination courante = pagination;
            Mesure<Tranche<T>> page = mesurer(() -> lecture.apply(courante));
            pages.add(page);
            if (page.resultat().curseurSuivant().isEmpty()) {
                return pages;
            }
            pagination = new Pagination(taille, page.resultat().suivant());
        }
        throw new AssertionError("plus de 100 pages : les curseurs ne progressent pas");
    }

    private <T> Mesure<T> mesurerEnEcriture(Supplier<T> operation) {
        return mesurerDans(transaction, operation);
    }

    private <T> Mesure<T> mesurerDans(TransactionTemplate modele, Supplier<T> operation) {
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiques.clear();
        T resultat = modele.execute(statut -> operation.get());
        return new Mesure<>(resultat, statistiques.getPrepareStatementCount());
    }

    private Compte compte(String role, String nom) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, 'x', ?)",
            id, nom, id + "@example.test", role);
        return new Compte(id, nom);
    }

    /** Demande insérée en JDBC, reçue {@code rang} heures après T : plus le rang est grand, plus elle est récente. */
    private Demande demande(Compte client, Compte prestataire, int rang) {
        UUID id = UUID.randomUUID();
        LocalDateTime creee = T.plusHours(rang);
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, description, adresse, latitude, longitude,
                                  statut, created_at, updated_at)
            VALUES (?, ?, ?, 'PLOMBERIE', ?, ?, ?, ?, ?, 'OUVERTE', ?, ?)""",
            id, client.id(), prestataire == null ? null : prestataire.id(), "Fuite n° " + rang, "Sous l'évier",
            "Yopougon, Niangon", 5.33 + rang / 1000.0, -4.08, Timestamp.valueOf(creee), Timestamp.valueOf(creee.plusMinutes(5)));
        return Demande.builder()
            .id(id)
            .clientId(client.id()).clientNom(client.nom())
            .prestataireId(prestataire == null ? null : prestataire.id())
            .prestataireNom(prestataire == null ? null : prestataire.nom())
            .categorie(CategorieService.PLOMBERIE).titre("Fuite n° " + rang).description("Sous l'évier")
            .adresse("Yopougon, Niangon").latitude(5.33 + rang / 1000.0).longitude(-4.08)
            .statut(StatutDemande.OUVERTE)
            .createdAt(creee).updatedAt(creee.plusMinutes(5))
            .build();
    }

    private record Compte(UUID id, String nom) {
    }

    private record Mesure<T>(T resultat, long instructions) {
    }
}
