package com.kartier.domain.model.kyc;

import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.exception.DecisionKycInvalideException;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Dossier de vérification d'identité d'un prestataire (#8) : la pièce soumise et la décision d'un administrateur.
 *
 * <p>Transitions :
 * <ul>
 *   <li>NOT_SUBMITTED ou REJECTED → PENDING : soumission par le prestataire ({@link #soumettre}) ; une resoumission
 *       remplace la pièce et efface la décision précédente ;</li>
 *   <li>PENDING → APPROVED ou REJECTED : décision d'un administrateur ({@link #decider}), un refus exigeant un
 *       motif.</li>
 * </ul>
 * Toute autre transition est refusée ({@link ConflitKycException}). Le dossier ne référence la pièce que par une clé
 * opaque attribuée par le stockage : ni chemin, ni URL. Instances immuables : chaque transition renvoie un nouveau
 * dossier.
 */
public final class DossierKyc {

    /** Le motif est repris dans la notification au prestataire (500 caractères au plus, V11) : il doit y tenir. */
    public static final int MOTIF_LONGUEUR_MAX = 400;

    private final UUID prestataireId;
    private final StatutKyc statut;
    private final String cleDocument;
    private final TypeDocumentKyc typeDocument;
    private final LocalDateTime soumisLe;
    private final LocalDateTime decideLe;
    private final UUID decidePar;
    private final String motifRefus;

    private DossierKyc(Builder b) {
        this.prestataireId = b.prestataireId;
        this.statut = b.statut;
        this.cleDocument = b.cleDocument;
        this.typeDocument = b.typeDocument;
        this.soumisLe = b.soumisLe;
        this.decideLe = b.decideLe;
        this.decidePar = b.decidePar;
        this.motifRefus = b.motifRefus;
    }

    /** Dossier d'un prestataire qui n'a encore rien soumis : il n'existe pas en base. */
    public static DossierKyc nonSoumis(UUID prestataireId) {
        return builder()
            .prestataireId(Objects.requireNonNull(prestataireId, "prestataireId"))
            .statut(StatutKyc.NOT_SUBMITTED)
            .build();
    }

    /**
     * Refuse une soumission impossible dans l'état actuel. Appelée avant d'écrire le fichier, pour ne rien
     * stocker qui serait aussitôt rejeté.
     *
     * @throws ConflitKycException pendant l'examen ou après validation
     */
    public void exigerSoumissionPossible() {
        if (statut.permetSoumission()) {
            return;
        }
        throw new ConflitKycException(switch (statut) {
            case PENDING -> "Votre pièce d'identité est en cours d'examen : attendez la décision avant d'en soumettre une autre";
            case APPROVED -> "Votre identité est déjà vérifiée : aucune nouvelle pièce n'est nécessaire";
            case NOT_SUBMITTED, REJECTED -> throw new IllegalStateException("statut qui permet la soumission : " + statut);
        });
    }

    /**
     * Soumission (ou resoumission après refus) d'une pièce enregistrée sous {@code cleDocument}.
     *
     * @throws ConflitKycException pendant l'examen ou après validation
     */
    public DossierKyc soumettre(String cleDocument, TypeDocumentKyc type, LocalDateTime maintenant) {
        exigerSoumissionPossible();
        if (cleDocument == null || cleDocument.isBlank()) {
            throw new IllegalArgumentException("Une soumission désigne la pièce par sa clé de stockage");
        }
        return toBuilder()
            .statut(StatutKyc.PENDING)
            .cleDocument(cleDocument)
            .typeDocument(Objects.requireNonNull(type, "type"))
            .soumisLe(horodatage(maintenant))
            .decideLe(null)
            .decidePar(null)
            .motifRefus(null)
            .build();
    }

    /**
     * Décision d'un administrateur. Contrôles dans cet ordre : décision possible (400), dossier en attente (409),
     * motif (400).
     *
     * @throws DecisionKycInvalideException si la décision n'est ni APPROVED ni REJECTED, si un refus n'a pas de motif
     *                                      valide, ou si une validation porte un motif
     * @throws ConflitKycException          si le dossier n'est pas en attente
     */
    public DossierKyc decider(StatutKyc decision, UUID adminId, String motif, LocalDateTime maintenant) {
        if (decision == null || !decision.estUneDecision()) {
            throw DecisionKycInvalideException.decisionAttendue();
        }
        Objects.requireNonNull(adminId, "adminId");
        if (statut != StatutKyc.PENDING) {
            throw new ConflitKycException("Ce dossier est " + statut
                + " : seul un dossier en attente (PENDING) peut être validé ou refusé");
        }
        String motifNet = motif == null ? "" : motif.strip();
        if (decision == StatutKyc.APPROVED && !motifNet.isEmpty()) {
            throw DecisionKycInvalideException.motifReserveAuRefus();
        }
        return toBuilder()
            .statut(decision)
            .decideLe(horodatage(maintenant))
            .decidePar(adminId)
            .motifRefus(decision == StatutKyc.REJECTED ? motifDeRefusValide(motifNet) : null)
            .build();
    }

    /** Vrai dès qu'une pièce a été soumise (tout statut sauf NOT_SUBMITTED). */
    public boolean aUnDocument() {
        return cleDocument != null;
    }

    private static String motifDeRefusValide(String motifNet) {
        if (motifNet.isEmpty()) {
            throw DecisionKycInvalideException.motifObligatoire();
        }
        if (motifNet.chars().anyMatch(DossierKyc::estUnCaractereDeControleInterdit)) {
            throw DecisionKycInvalideException.motifAvecCaractereDeControle();
        }
        if (motifNet.length() > MOTIF_LONGUEUR_MAX) {
            throw DecisionKycInvalideException.motifTropLong(motifNet.length());
        }
        return motifNet;
    }

    /**
     * Caractères de contrôle refusés, sauf la mise en forme d'un texte (saut de ligne, retour chariot, tabulation) :
     * PostgreSQL refuse l'octet nul, et le motif est affiché au prestataire.
     */
    private static boolean estUnCaractereDeControleInterdit(int caractere) {
        return Character.isISOControl(caractere) && caractere != '\n' && caractere != '\r' && caractere != '\t';
    }

    /** Précision de stockage commune à la JVM et à PostgreSQL : ce qui est renvoyé est ce qui sera relu. */
    private static LocalDateTime horodatage(LocalDateTime maintenant) {
        return Objects.requireNonNull(maintenant, "maintenant").truncatedTo(ChronoUnit.MICROS);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Builder pré-rempli avec une copie de tous les champs ({@code DossierKycTest} échoue si un champ est oublié). */
    public Builder toBuilder() {
        return new Builder()
            .prestataireId(prestataireId)
            .statut(statut)
            .cleDocument(cleDocument)
            .typeDocument(typeDocument)
            .soumisLe(soumisLe)
            .decideLe(decideLe)
            .decidePar(decidePar)
            .motifRefus(motifRefus);
    }

    public UUID getPrestataireId()            { return prestataireId; }
    public StatutKyc getStatut()              { return statut; }
    public String getCleDocument()            { return cleDocument; }
    public TypeDocumentKyc getTypeDocument()  { return typeDocument; }
    public LocalDateTime getSoumisLe()        { return soumisLe; }
    public LocalDateTime getDecideLe()        { return decideLe; }
    public UUID getDecidePar()                { return decidePar; }
    public String getMotifRefus()             { return motifRefus; }

    /**
     * Reconstitution sans contrôle métier (persistance, tests) : un dossier enregistré reste lisible même si une
     * règle change plus tard.
     */
    public static final class Builder {
        private UUID prestataireId;
        private StatutKyc statut;
        private String cleDocument;
        private TypeDocumentKyc typeDocument;
        private LocalDateTime soumisLe;
        private LocalDateTime decideLe;
        private UUID decidePar;
        private String motifRefus;

        private Builder() {
        }

        public Builder prestataireId(UUID prestataireId)        { this.prestataireId = prestataireId; return this; }
        public Builder statut(StatutKyc statut)                 { this.statut = statut; return this; }
        public Builder cleDocument(String cleDocument)          { this.cleDocument = cleDocument; return this; }
        public Builder typeDocument(TypeDocumentKyc type)       { this.typeDocument = type; return this; }
        public Builder soumisLe(LocalDateTime soumisLe)         { this.soumisLe = soumisLe; return this; }
        public Builder decideLe(LocalDateTime decideLe)         { this.decideLe = decideLe; return this; }
        public Builder decidePar(UUID decidePar)                { this.decidePar = decidePar; return this; }
        public Builder motifRefus(String motifRefus)            { this.motifRefus = motifRefus; return this; }

        public DossierKyc build() {
            return new DossierKyc(this);
        }
    }
}
