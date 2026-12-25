package com.kartier.application.fake;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.ActeurLitige;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.DecisionLitige;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.domain.model.litige.StatutLitige;

import java.time.LocalDateTime;
import java.util.UUID;

/** Données de test des litiges (#9) : demandes et litiges complets, à chaque étape (une nouvelle instance par appel). */
public final class Litiges {

    public static final String DESCRIPTION = "Le chauffe-eau fuit toujours depuis l'intervention de lundi.";
    public static final String MOTIVATION = "Les photos montrent une fuite persistante : intervention non conforme.";

    private Litiges() {
    }

    /** Demande « Chauffe-eau qui fuit » de {@code client}, prise par {@code prestataire}, mise à jour à {@code majLe}. */
    public static Demande demande(UUID id, UUID client, UUID prestataire, StatutDemande statut, LocalDateTime majLe) {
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

    /** Litige OPEN de {@code auteur} (client ou prestataire de la demande), ouvert à {@code ouvertLe}. */
    public static Litige ouvert(UUID id, Demande demande, UUID auteur, LocalDateTime ouvertLe) {
        boolean client = auteur.equals(demande.getClientId());
        return Litige.builder()
            .id(id)
            .demandeId(demande.getId())
            .auteurId(auteur)
            .roleAuteur(client ? ParticipantDemande.CLIENT : ParticipantDemande.PRESTATAIRE)
            .motif(client ? MotifLitige.PRESTATION_NON_CONFORME : MotifLitige.NON_PAIEMENT)
            .description(DESCRIPTION)
            .statut(StatutLitige.OPEN)
            .ouvertLe(ouvertLe)
            .build();
    }

    /** Le même litige, passé en médiation à {@code mediationLe} à la demande de la partie mise en cause. */
    public static Litige enMediation(Litige ouvert, LocalDateTime mediationLe) {
        return ouvert.toBuilder()
            .statut(StatutLitige.MEDIATION)
            .mediationLe(mediationLe)
            .mediationDemandeePar(ActeurLitige.DEFENDEUR)
            .build();
    }

    /** Le même litige, passé en arbitrage à {@code arbitrageLe} à la demande de son auteur. */
    public static Litige enArbitrage(Litige enMediation, LocalDateTime arbitrageLe) {
        return enMediation.toBuilder()
            .statut(StatutLitige.ARBITRATION)
            .arbitrageLe(arbitrageLe)
            .arbitrageDemandePar(ActeurLitige.AUTEUR)
            .build();
    }

    /** Le même litige, tranché à {@code decideLe} par {@code admin}. */
    public static Litige tranche(Litige enCours, BeneficiaireDecision enFaveurDe, int partPrestataire, UUID admin,
                                 LocalDateTime decideLe) {
        return enCours.toBuilder()
            .statut(StatutLitige.RESOLVED)
            .closLe(decideLe)
            .decision(new DecisionLitige(enFaveurDe, partPrestataire, MOTIVATION, admin, decideLe))
            .build();
    }

    /** Le même litige, retiré par son auteur à {@code closLe}. */
    public static Litige retire(Litige ouvert, LocalDateTime closLe) {
        return ouvert.toBuilder().statut(StatutLitige.CLOSED).closLe(closLe).build();
    }
}
