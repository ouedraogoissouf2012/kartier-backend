package com.kartier.infrastructure.stockage;

import com.kartier.application.port.out.StockageDocumentPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.UUID;

/**
 * Coffre des pièces d'identité sur le système de fichiers local (#8).
 *
 * <ul>
 *   <li><b>Emplacement</b> : {@code KARTIER_KYC_REPERTOIRE}, chemin absolu obligatoire, hors de tout dossier servi
 *       (l'application ne sert aucun fichier du disque ; un serveur frontal ne doit pas non plus exposer ce
 *       répertoire). Créé au démarrage s'il manque, accessible au seul compte de l'application sur POSIX ;</li>
 *   <li><b>Noms</b> : le nom d'un fichier est sa clé, un UUID aléatoire tiré ici. Toute clé reçue est revalidée
 *       (UUID canonique) avant de toucher au disque : ni {@code ../}, ni chemin absolu, ni nom d'origine ;</li>
 *   <li><b>Contenu</b> : chiffré ({@link ChiffrementDocument}), lié à sa clé ;</li>
 *   <li><b>Transactions</b> : un fichier écrit dans une transaction annulée est effacé ; une suppression attend la
 *       validation. Une transaction active est exigée pour écrire ou supprimer.</li>
 * </ul>
 * Dette assumée : un arrêt brutal entre l'écriture du fichier et la validation laisse un fichier orphelin (chiffré,
 * référencé par aucun dossier) ; aucun balayage ne les efface encore.
 */
@Component
public class StockageDocumentFichierLocal implements StockageDocumentPort {

    private static final Logger LOG = LoggerFactory.getLogger(StockageDocumentFichierLocal.class);

    private static final Set<PosixFilePermission> DROITS_REPERTOIRE = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> DROITS_FICHIER = PosixFilePermissions.fromString("rw-------");

    private final Path repertoire;
    private final ChiffrementDocument chiffrement;

    /** Configuration de l'application : les deux valeurs sont validées ici, donc au démarrage. */
    @Autowired
    public StockageDocumentFichierLocal(@Value("${kartier.kyc.repertoire:}") String repertoire,
                                        @Value("${kartier.kyc.cle-chiffrement:}") String cleChiffrement) {
        this(repertoireConfigure(repertoire), new ChiffrementDocument(CleChiffrementDocument.depuis(cleChiffrement)));
    }

    StockageDocumentFichierLocal(Path repertoire, ChiffrementDocument chiffrement) {
        this.repertoire = preparer(repertoire.toAbsolutePath().normalize());
        this.chiffrement = chiffrement;
    }

    @Override
    public String enregistrer(byte[] contenu) {
        exigerUneTransaction("enregistrer");
        String cle = UUID.randomUUID().toString();
        Path fichier = fichier(cle);
        byte[] chiffre = chiffrement.chiffrer(contenu, donneesAssociees(cle));
        try {
            // CREATE_NEW : jamais d'écrasement. En cas de collision (2^-122), le fichier d'autrui n'est pas touché.
            Files.write(fichier, chiffre, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException collision) {
            throw new IllegalStateException("Clé de document déjà attribuée", collision);
        } catch (IOException echec) {
            effacer(fichier, "écriture interrompue");
            throw new UncheckedIOException("Écriture de la pièce d'identité impossible", echec);
        }
        try {
            restreindre(fichier, DROITS_FICHIER);
        } catch (IOException echec) {
            effacer(fichier, "droits non appliqués");
            throw new UncheckedIOException("Droits de la pièce d'identité non appliqués", echec);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int statut) {
                if (statut != STATUS_COMMITTED) {
                    effacer(fichier, "transaction annulée");
                }
            }
        });
        return cle;
    }

    @Override
    public byte[] lire(String cle) {
        Path fichier = fichier(cle);
        byte[] contenu;
        try {
            contenu = Files.readAllBytes(fichier);
        } catch (NoSuchFileException absent) {
            LOG.error("Pièce d'identité absente du disque : {}", cle);
            throw new DocumentIllisibleException("Pièce d'identité absente du stockage", absent);
        } catch (IOException echec) {
            throw new UncheckedIOException("Lecture de la pièce d'identité impossible", echec);
        }
        try {
            return chiffrement.dechiffrer(contenu, donneesAssociees(cle));
        } catch (DocumentIllisibleException illisible) {
            LOG.error("Pièce d'identité illisible : {} ({})", cle, illisible.getMessage());
            throw illisible;
        }
    }

    @Override
    public void supprimer(String cle) {
        Path fichier = fichier(cle);
        exigerUneTransaction("supprimer");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                effacer(fichier, "remplacée");
            }
        });
    }

    /**
     * Chemin du fichier d'une clé. Seul un UUID canonique (minuscules, avec tirets) est accepté : la forme
     * attribuée par {@link #enregistrer}. {@code UUID.fromString} seul ne suffit pas, il accepte « 1-1-1-1-1 ».
     */
    private Path fichier(String cle) {
        if (cle == null || !estUnUuidCanonique(cle)) {
            throw new IllegalArgumentException("Clé de document invalide");
        }
        Path fichier = repertoire.resolve(cle).normalize();
        if (!repertoire.equals(fichier.getParent())) {
            throw new IllegalArgumentException("Clé de document invalide");
        }
        return fichier;
    }

    private static boolean estUnUuidCanonique(String cle) {
        try {
            return UUID.fromString(cle).toString().equals(cle);
        } catch (IllegalArgumentException pasUnUuid) {
            return false;
        }
    }

    private static byte[] donneesAssociees(String cle) {
        return cle.getBytes(StandardCharsets.US_ASCII);
    }

    private static void exigerUneTransaction(String operation) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()
            || !TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                "Stockage des pièces d'identité : « " + operation + " » exige la transaction du use case appelant");
        }
    }

    /** Ne lève jamais : appelé après la fin de la transaction, où une exception ne pourrait plus rien annuler. */
    private static void effacer(Path fichier, String raison) {
        try {
            Files.deleteIfExists(fichier);
        } catch (IOException echec) {
            LOG.warn("Pièce d'identité {} non effacée ({}) : à supprimer à la main", fichier.getFileName(), raison, echec);
        }
    }

    private static Path repertoireConfigure(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            throw new IllegalStateException("KARTIER_KYC_REPERTOIRE manquant : chemin absolu du répertoire des pièces "
                + "d'identité, hors de tout dossier servi par un serveur web");
        }
        Path chemin = Path.of(valeur.strip());
        if (!chemin.isAbsolute()) {
            throw new IllegalStateException("KARTIER_KYC_REPERTOIRE doit être un chemin absolu : un chemin relatif "
                + "dépendrait du dossier de lancement");
        }
        return chemin;
    }

    /** Crée le répertoire s'il manque, puis vérifie qu'on peut y écrire et y effacer (échec au démarrage sinon). */
    private static Path preparer(Path repertoire) {
        try {
            if (!Files.exists(repertoire)) {
                Files.createDirectories(repertoire, droits(DROITS_REPERTOIRE));
                restreindre(repertoire, DROITS_REPERTOIRE);
            }
            if (!Files.isDirectory(repertoire)) {
                throw new IllegalStateException("KARTIER_KYC_REPERTOIRE ne désigne pas un répertoire : " + repertoire);
            }
            avertirSiDroitsTropLarges(repertoire);
            Path controle = Files.createTempFile(repertoire, "controle-", ".tmp");
            Files.delete(controle);
            return repertoire;
        } catch (IOException echec) {
            throw new IllegalStateException("Répertoire des pièces d'identité inutilisable : " + repertoire, echec);
        }
    }

    private static void avertirSiDroitsTropLarges(Path repertoire) throws IOException {
        if (posix() && !DROITS_REPERTOIRE.containsAll(Files.getPosixFilePermissions(repertoire))) {
            LOG.warn("Répertoire des pièces d'identité accessible à d'autres comptes que celui de l'application : {}",
                repertoire);
        }
    }

    private static FileAttribute<?>[] droits(Set<PosixFilePermission> droits) {
        return posix() ? new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(droits)} : new FileAttribute<?>[0];
    }

    /** Fixe les droits explicitement : le masque de création (umask) peut retirer des droits, jamais en ajouter. */
    private static void restreindre(Path chemin, Set<PosixFilePermission> droits) throws IOException {
        if (posix()) {
            Files.setPosixFilePermissions(chemin, droits);
        }
    }

    private static boolean posix() {
        return FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    }
}
