package com.kartier.infrastructure.persistence.adapter;

import com.kartier.application.fake.Sequestres;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.domain.model.litige.Repartition;
import com.kartier.domain.model.litige.SituationLitigieuse;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.sequestre.MotifCloture;
import com.kartier.domain.model.sequestre.Sequestre;
import com.kartier.domain.model.sequestre.StatutSequestre;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.TransactionsConcurrentes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code SequestrePersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V23 comprise). Ce qu'un faux ne
 * peut pas prouver : un seul séquestre par demande et par devis, la mise à jour conditionnelle qui empêche un double
 * règlement même quand la seconde transaction est réellement bloquée par la première, la traduction de ces cas (et
 * d'eux seuls) en {@link ConflitSequestreException}, l'aller-retour sans perte, et une présélection de la tâche
 * planifiée qui retient <b>exactement</b> les séquestres que le domaine fait changer.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SequestrePersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SequestrePersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 9, 30, 15, 123_456_789);
    /** Pour les états construits par le builder de test, hors domaine : à la microseconde, comme le domaine les écrit. */
    private static final LocalDateTime T0_MICROS = T0.truncatedTo(ChronoUnit.MICROS);
    /** Dates très anciennes : nos séquestres passent devant ceux des autres classes de test dans les présélections. */
    private static final LocalDateTime JADIS = LocalDateTime.of(1990, 1, 1, 8, 0);

    @Autowired
    private SequestrePersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    /** Rang de création des cas de la présélection : des dates distinctes, dans l'ordre d'insertion. */
    private int rang;
    private UUID client;
    private UUID prestataire;
    private UUID admin;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        client = utilisateur("CLIENT");
        prestataire = utilisateur("PRESTATAIRE");
        admin = utilisateur("ADMIN");
    }

    @Test
    @DisplayName("ouvrir : identifiant attribué ; relu identique (dates à la microseconde), par identifiant ou par demande")
    void ouvrirPuisRelire() {
        Demande demande = demande(StatutDemande.EN_COURS, T0.minusDays(1));
        Sequestre ouvert = dansUneTransaction(() -> adapter.ouvrir(Sequestre.ouvrir(demande, devisAccepte(demande), T0)));

        assertThat(ouvert.getId()).isNotNull();
        assertThat(ouvert.getCreeLe()).isEqualTo(T0.withNano(123_456_000));
        assertThat(adapter.findById(ouvert.getId())).get().usingRecursiveComparison().isEqualTo(ouvert);
        assertThat(adapter.findByDemandeId(demande.getId())).get().usingRecursiveComparison().isEqualTo(ouvert);
        assertThat(adapter.findDemandeIdDe(ouvert.getId())).contains(demande.getId());
        assertThat(adapter.findById(UUID.randomUUID())).isEmpty();
        assertThat(adapter.findByDemandeId(UUID.randomUUID())).isEmpty();
        assertThat(adapter.findDemandeIdDe(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("tout le cycle est enregistré sans perte : encaissement, décision partagée d'un litige, règlement transmis")
    void cycleComplet() {
        Demande demande = demande(StatutDemande.TERMINEE, T0.minusDays(1));
        UUID litige = litigeTranche(demande.getId(), 40);
        Sequestre ouvert = dansUneTransaction(() -> adapter.ouvrir(Sequestre.ouvrir(demande, devisAccepte(demande), T0)));
        Sequestre detenu = dansUneTransaction(() -> adapter.enregistrer(ouvert,
            ouvert.encaisser("FLW-CYCLE-" + ouvert.getId(), Sequestres.MONTANT, T0.plusHours(1)).orElseThrow()));
        Sequestre reparti = dansUneTransaction(() -> adapter.enregistrer(detenu, Sequestres.regle(detenu,
            new Repartition(10_000, 15_000), MotifCloture.DECISION_LITIGE, litige, T0_MICROS.plusDays(2))));
        Sequestre transmis = dansUneTransaction(() -> adapter.enregistrer(reparti,
            reparti.reglementTransmis("FLW-REG-" + ouvert.getId(), T0.plusDays(2).plusMinutes(5))));

        assertThat(adapter.findById(ouvert.getId())).get().usingRecursiveComparison().isEqualTo(transmis);
        assertThat(transmis).hasNoNullFieldsOrProperties();
        assertThat(transmis.getStatut()).isEqualTo(StatutSequestre.SPLIT);
    }

    @Test
    @DisplayName("un séquestre par demande et par devis : un second est refusé (409), rien n'est écrit")
    void unSeulSequestre() {
        Demande demande = demande(StatutDemande.EN_COURS, T0.minusDays(1));
        UUID devis = devisAccepte(demande).getId();
        Sequestre premier = Sequestres.enAttente(null, demande, devis, T0);
        dansUneTransaction(() -> adapter.ouvrir(premier));
        Demande autre = demande(StatutDemande.EN_COURS, T0.minusDays(1));

        assertConflit(() -> dansUneTransaction(() -> adapter.ouvrir(premier)), Motif.SEQUESTRE_EXISTANT);
        assertConflit(() -> dansUneTransaction(() -> adapter.ouvrir(Sequestres.enAttente(null, autre, devis, T0))),
            Motif.SEQUESTRE_EXISTANT);
        assertThat(nombreDeSequestres(demande.getId())).isEqualTo(1);
        assertThat(nombreDeSequestres(autre.getId())).isZero();
    }

    @Test
    @DisplayName("enregistrer n'écrit que si le statut et le règlement lus sont encore ceux de la base")
    void enregistrerEstConditionnel() {
        Sequestre detenu = detenu(demande(StatutDemande.TERMINEE, T0.minusDays(1)));
        Sequestre libere = dansUneTransaction(() -> adapter.enregistrer(detenu, liberer(detenu)));

        // Lecture périmée : le séquestre n'est plus HELD en base.
        assertConflit(() -> dansUneTransaction(() -> adapter.enregistrer(detenu, rembourser(detenu))),
            Motif.MODIFICATION_CONCURRENTE);
        Sequestre transmis = dansUneTransaction(() -> adapter.enregistrer(libere, libere.reglementTransmis("FLW-1-" + detenu.getId(), T0.plusDays(9))));
        // Règlement déjà transmis : une seconde transmission n'écrase pas la première.
        assertConflit(() -> dansUneTransaction(() -> adapter.enregistrer(libere, libere.reglementTransmis("FLW-2-" + detenu.getId(), T0.plusDays(9)))),
            Motif.MODIFICATION_CONCURRENTE);
        assertThat(adapter.findById(detenu.getId())).get().usingRecursiveComparison().isEqualTo(transmis);

        Sequestre fantome = detenu.toBuilder().id(UUID.randomUUID()).build();
        assertConflit(() -> dansUneTransaction(() -> adapter.enregistrer(fantome, liberer(fantome))), Motif.MODIFICATION_CONCURRENTE);
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(libere, rembourser(detenu))))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("une référence d'encaissement n'appartient qu'à un séquestre : un second usage est refusé (409)")
    void referenceDEncaissementUnique() {
        Sequestre premier = detenu(demande(StatutDemande.EN_COURS, T0.minusDays(1)));
        Demande autre = demande(StatutDemande.EN_COURS, T0.minusDays(1));
        Sequestre second = dansUneTransaction(() -> adapter.ouvrir(Sequestre.ouvrir(autre, devisAccepte(autre), T0)));

        assertConflit(() -> dansUneTransaction(() -> adapter.enregistrer(second,
            second.encaisser(premier.getReferenceEncaissement(), Sequestres.MONTANT, T0.plusHours(2)).orElseThrow())),
            Motif.ENCAISSEMENT_EN_DOUBLE);
        assertThat(adapter.findById(second.getId())).get().extracting(Sequestre::getStatut).isEqualTo(StatutSequestre.PENDING);
    }

    @Test
    @DisplayName("concurrence réelle : un remboursement bloqué par une libération en cours échoue (409) au lieu de régler deux fois")
    void doubleReglementImpossible() throws Exception {
        Sequestre detenu = detenu(demande(StatutDemande.TERMINEE, T0.minusDays(1)));

        Throwable echecDeLaSeconde = new TransactionsConcurrentes(transaction, jdbc).jouer(
            () -> adapter.enregistrer(detenu, liberer(detenu)),
            () -> adapter.enregistrer(detenu, rembourser(detenu)));

        assertThat(echecDeLaSeconde).isInstanceOf(ConflitSequestreException.class)
            .extracting("motif").isEqualTo(Motif.MODIFICATION_CONCURRENTE);
        assertThat(adapter.findById(detenu.getId())).get().extracting(Sequestre::getStatut).isEqualTo(StatutSequestre.RELEASED);
    }

    @Test
    @DisplayName("seules les violations d'unicité deviennent un conflit : les autres contraintes restent des erreurs franches")
    void autresContraintesNonTraduites() {
        Demande demande = demande(StatutDemande.EN_COURS, T0.minusDays(1));
        Sequestre detenu = detenu(demande);
        Sequestre libereSansRepartition = liberer(detenu).toBuilder().repartition(null).build();
        Sequestre devisInconnu = Sequestres.enAttente(null, demande(StatutDemande.EN_COURS, T0), UUID.randomUUID(), T0);

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(detenu, libereSansRepartition)))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ouvrir(devisInconnu)))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(adapter.findById(detenu.getId())).get().extracting(Sequestre::getStatut).isEqualTo(StatutSequestre.HELD);
    }

    @Test
    @DisplayName("présélection : exactement les séquestres que le domaine fait changer, frontière du délai comprise, le plus ancien d'abord")
    void presElection() {
        LocalDateTime maintenant = LocalDateTime.of(1990, 6, 1, 12, 0);
        LocalDateTime limite = Sequestre.clotureAuPlusTardPourLiberation(maintenant);
        Map<String, Cas> cas = new LinkedHashMap<>();
        cas.put("en attente, demande annulée", cas(StatutSequestre.PENDING, StatutDemande.ANNULEE, limite, null));
        cas.put("en attente, demande en cours", cas(StatutSequestre.PENDING, StatutDemande.EN_COURS, limite, null));
        cas.put("en attente, terminée depuis longtemps", cas(StatutSequestre.PENDING, StatutDemande.TERMINEE, limite.minusDays(30), null));
        cas.put("détenu, demande annulée", cas(StatutSequestre.HELD, StatutDemande.ANNULEE, limite, null));
        cas.put("détenu, terminée pile à la limite", cas(StatutSequestre.HELD, StatutDemande.TERMINEE, limite, null));
        cas.put("détenu, terminée une microseconde trop tard", cas(StatutSequestre.HELD, StatutDemande.TERMINEE, limite.plusNanos(1_000), null));
        cas.put("détenu, demande en cours", cas(StatutSequestre.HELD, StatutDemande.EN_COURS, limite.minusDays(30), null));
        cas.put("détenu, litige ouvert", cas(StatutSequestre.HELD, StatutDemande.TERMINEE, limite.minusDays(30), StatutLitige.OPEN));
        cas.put("détenu, litige en médiation", cas(StatutSequestre.HELD, StatutDemande.TERMINEE, limite.minusDays(30), StatutLitige.MEDIATION));
        cas.put("détenu, litige tranché, demande en cours", cas(StatutSequestre.HELD, StatutDemande.EN_COURS, limite.plusDays(5), StatutLitige.RESOLVED));
        cas.put("détenu, litige retiré", cas(StatutSequestre.HELD, StatutDemande.TERMINEE, limite.minusDays(1), StatutLitige.CLOSED));
        cas.put("libéré, demande annulée", cas(StatutSequestre.RELEASED, StatutDemande.ANNULEE, limite.minusDays(30), null));
        cas.put("annulé, demande annulée", cas(StatutSequestre.CANCELLED, StatutDemande.ANNULEE, limite.minusDays(30), null));

        List<UUID> nos = cas.values().stream().map(c -> c.sequestre().getId()).toList();
        List<UUID> retenus = adapter.findIdsARegulariser(limite, 10_000).stream().filter(nos::contains).toList();

        List<String> attendus = new ArrayList<>();
        cas.forEach((nom, c) -> {
            if (c.sequestre().regulariser(c.demande(), c.situation(), maintenant).isPresent()) {
                attendus.add(nom);
            }
        });
        assertThat(attendus).containsExactly("en attente, demande annulée", "détenu, demande annulée",
            "détenu, terminée pile à la limite", "détenu, litige tranché, demande en cours", "détenu, litige retiré");
        assertThat(retenus).containsExactlyElementsOf(attendus.stream().map(nom -> cas.get(nom).sequestre().getId()).toList());
        assertThat(adapter.findIdsARegulariser(limite, 2)).containsExactlyElementsOf(retenus.subList(0, 2));
    }

    @Test
    @DisplayName("règlements à transmettre : les seuls réglés non transmis, le plus anciennement réglé d'abord")
    void reglementsATransmettre() {
        Sequestre premier = regle(demande(StatutDemande.TERMINEE, JADIS), JADIS.plusDays(9));
        Sequestre second = regle(demande(StatutDemande.TERMINEE, JADIS), JADIS.plusDays(8));
        Sequestre transmis = regle(demande(StatutDemande.TERMINEE, JADIS), JADIS.plusDays(7));
        dansUneTransaction(() -> adapter.enregistrer(transmis, transmis.reglementTransmis("FLW-T-" + transmis.getId(), JADIS.plusDays(10))));
        Sequestre detenu = detenu(demande(StatutDemande.TERMINEE, JADIS));

        List<UUID> nos = List.of(premier.getId(), second.getId(), transmis.getId(), detenu.getId());
        assertThat(adapter.findIdsReglementATransmettre(10_000).stream().filter(nos::contains).toList())
            .containsExactly(second.getId(), premier.getId());
        assertThat(adapter.findIdsReglementATransmettre(1)).hasSize(1);
    }

    @Test
    @DisplayName("une demande qui porte un séquestre ne peut pas être supprimée")
    void suppressionDeLaDemandeRefusee() {
        Demande demande = demande(StatutDemande.EN_COURS, T0.minusDays(1));
        dansUneTransaction(() -> adapter.ouvrir(Sequestre.ouvrir(demande, devisAccepte(demande), T0)));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM demandes WHERE id = ?", demande.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(nombreDeSequestres(demande.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("les écritures exigent la transaction du use case appelant")
    void ecrituresHorsTransactionRefusees() {
        Demande demande = demande(StatutDemande.EN_COURS, T0.minusDays(1));
        assertThatThrownBy(() -> adapter.ouvrir(Sequestre.ouvrir(demande, devisAccepte(demande), T0)))
            .isInstanceOf(IllegalTransactionStateException.class);
        Sequestre detenu = detenu(demande(StatutDemande.TERMINEE, T0.minusDays(1)));
        assertThatThrownBy(() -> adapter.enregistrer(detenu, liberer(detenu)))
            .isInstanceOf(IllegalTransactionStateException.class);
    }

    // --- Données -----------------------------------------------------------------------------------------------

    private record Cas(Sequestre sequestre, Demande demande, SituationLitigieuse situation) {}

    /** Séquestre au {@code statut} donné, en base, sur une demande {@code statutDemande} mise à jour à {@code majLe}. */
    private Cas cas(StatutSequestre statut, StatutDemande statutDemande, LocalDateTime majLe, StatutLitige litige) {
        Demande demande = demande(statutDemande, majLe);
        List<Litige> litiges = litige == null ? List.of() : List.of(litige(demande, litige));
        Sequestre enAttente = Sequestres.enAttente(null, demande, devisAccepte(demande).getId(), JADIS.plusMinutes(rang++));
        Sequestre etat = switch (statut) {
            case PENDING -> enAttente;
            case HELD -> Sequestres.detenu(enAttente, JADIS.plusHours(1)).toBuilder()
                .referenceEncaissement("FLW-CAS-" + UUID.randomUUID()).build();
            case CANCELLED -> Sequestres.annule(enAttente, JADIS.plusHours(1));
            case RELEASED -> Sequestres.regle(Sequestres.detenu(enAttente, JADIS.plusHours(1)).toBuilder()
                    .referenceEncaissement("FLW-CAS-" + UUID.randomUUID()).build(),
                new Repartition(Sequestres.MONTANT, 0), MotifCloture.CONFIRMATION_CLIENT, null, JADIS.plusHours(2));
            case REFUNDED, SPLIT -> throw new IllegalArgumentException(statut.name());
        };
        Sequestre enBase = dansUneTransaction(() -> adapter.ouvrir(etat));
        return new Cas(enBase, demande, SituationLitigieuse.de(demande, litiges));
    }

    private Sequestre detenu(Demande demande) {
        Sequestre ouvert = dansUneTransaction(() -> adapter.ouvrir(Sequestre.ouvrir(demande, devisAccepte(demande), T0)));
        return dansUneTransaction(() -> adapter.enregistrer(ouvert,
            ouvert.encaisser("FLW-" + ouvert.getId(), Sequestres.MONTANT, T0.plusHours(1)).orElseThrow()));
    }

    private Sequestre regle(Demande demande, LocalDateTime closLe) {
        Sequestre enAttente = Sequestres.enAttente(null, demande, devisAccepte(demande).getId(), JADIS);
        Sequestre detenu = Sequestres.detenu(enAttente, JADIS.plusHours(1)).toBuilder()
            .referenceEncaissement("FLW-R-" + UUID.randomUUID()).build();
        return dansUneTransaction(() -> adapter.ouvrir(Sequestres.regle(detenu, new Repartition(Sequestres.MONTANT, 0),
            MotifCloture.LIBERATION_AUTOMATIQUE, null, closLe)));
    }

    private static Sequestre liberer(Sequestre detenu) {
        return Sequestres.regle(detenu, new Repartition(detenu.getMontantXof(), 0), MotifCloture.CONFIRMATION_CLIENT, null,
            T0_MICROS.plusDays(8));
    }

    private static Sequestre rembourser(Sequestre detenu) {
        return Sequestres.regle(detenu, new Repartition(0, detenu.getMontantXof()), MotifCloture.DEMANDE_ANNULEE, null,
            T0_MICROS.plusDays(8));
    }

    private <R> R dansUneTransaction(Supplier<R> ecriture) {
        return transaction.execute(statut -> ecriture.get());
    }

    private void assertConflit(org.assertj.core.api.ThrowableAssert.ThrowingCallable appel, Motif motif) {
        assertThatThrownBy(appel).isInstanceOf(ConflitSequestreException.class).extracting("motif").isEqualTo(motif);
    }

    private int nombreDeSequestres(UUID demande) {
        Integer nombre = jdbc.queryForObject("SELECT count(*) FROM transactions WHERE demande_id = ?", Integer.class, demande);
        return nombre == null ? 0 : nombre;
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    /** Demande du client, prise par le prestataire, au statut donné, mise à jour à {@code majLe}. */
    private Demande demande(StatutDemande statut, LocalDateTime majLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            id, client, prestataire, "PLOMBERIE", "Chauffe-eau qui fuit", statut.name(),
            Timestamp.valueOf(majLe.minusDays(10)), Timestamp.valueOf(majLe));
        return Demande.builder()
            .id(id)
            .clientId(client)
            .prestataireId(prestataire)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Chauffe-eau qui fuit")
            .statut(statut)
            .createdAt(majLe.minusDays(10))
            .updatedAt(majLe)
            .build();
    }

    /** Devis de 25 000 FCFA accepté sur la demande, en base. */
    private com.kartier.domain.model.Devis devisAccepte(Demande demande) {
        UUID id = UUID.randomUUID();
        LocalDateTime proposeLe = JADIS.minusDays(3);
        jdbc.update("INSERT INTO devis (id, demande_id, prestataire_id, montant_xof, description, statut, propose_le, expire_le, cloture_le) "
                + "VALUES (?, ?, ?, ?, ?, 'ACCEPTE', ?, ?, ?)",
            id, demande.getId(), prestataire, Sequestres.MONTANT, "Remplacement du chauffe-eau",
            Timestamp.valueOf(proposeLe), Timestamp.valueOf(proposeLe.plusDays(30)), Timestamp.valueOf(proposeLe.plusDays(1)));
        return com.kartier.domain.model.Devis.builder()
            .id(id)
            .demandeId(demande.getId())
            .prestataireId(prestataire)
            .montantXof(Sequestres.MONTANT)
            .description("Remplacement du chauffe-eau")
            .statut(com.kartier.domain.model.StatutDevis.ACCEPTE)
            .proposeLe(proposeLe)
            .expireLe(proposeLe.plusDays(30))
            .clotureLe(proposeLe.plusDays(1))
            .build();
    }

    /** Litige du client sur la demande, au statut donné, en base ; le même, côté domaine. */
    private Litige litige(Demande demande, StatutLitige statut) {
        UUID id = UUID.randomUUID();
        LocalDateTime ouvertLe = JADIS.plusDays(1);
        LocalDateTime mediationLe = statut == StatutLitige.OPEN || statut == StatutLitige.CLOSED ? null : ouvertLe.plusHours(1);
        LocalDateTime closLe = statut == StatutLitige.RESOLVED || statut == StatutLitige.CLOSED ? ouvertLe.plusHours(2) : null;
        DecisionLitige decision = statut == StatutLitige.RESOLVED
            ? new DecisionLitige(BeneficiaireDecision.PRESTATAIRE, 100, "Prestation conforme, photos à l'appui.", admin, closLe)
            : null;
        jdbc.update("INSERT INTO disputes (id, demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le, "
                + "mediation_le, mediation_demandee_par, clos_le, en_faveur_de, part_prestataire_pourcent, motivation, decide_par) "
                + "VALUES (?, ?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            id, demande.getId(), client, "Le chauffe-eau fuit toujours depuis l'intervention.", statut.name(),
            Timestamp.valueOf(ouvertLe), mediationLe == null ? null : Timestamp.valueOf(mediationLe),
            mediationLe == null ? null : "DEFENDEUR", closLe == null ? null : Timestamp.valueOf(closLe),
            decision == null ? null : "PRESTATAIRE", decision == null ? null : (short) 100,
            decision == null ? null : decision.motivation(), decision == null ? null : admin);
        return Litige.builder()
            .id(id)
            .demandeId(demande.getId())
            .auteurId(client)
            .roleAuteur(ParticipantDemande.CLIENT)
            .motif(MotifLitige.PRESTATION_NON_CONFORME)
            .description("Le chauffe-eau fuit toujours depuis l'intervention.")
            .statut(statut)
            .ouvertLe(ouvertLe)
            .mediationLe(mediationLe)
            .mediationDemandeePar(mediationLe == null ? null : ActeurLitige.DEFENDEUR)
            .closLe(closLe)
            .decision(decision)
            .build();
    }

    /** Litige tranché (partage) sur la demande, en base. */
    private UUID litigeTranche(UUID demande, int partPrestataire) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO disputes (id, demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le, "
                + "mediation_le, mediation_demandee_par, clos_le, en_faveur_de, part_prestataire_pourcent, motivation, decide_par) "
                + "VALUES (?, ?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', ?, 'RESOLVED', ?, ?, 'DEFENDEUR', ?, 'PARTAGE', ?, ?, ?)",
            id, demande, client, "Le chauffe-eau fuit toujours depuis l'intervention.", Timestamp.valueOf(T0),
            Timestamp.valueOf(T0.plusHours(1)), Timestamp.valueOf(T0.plusHours(2)), (short) partPrestataire,
            "Torts partagés constatés par le médiateur.", admin);
        return id;
    }
}
