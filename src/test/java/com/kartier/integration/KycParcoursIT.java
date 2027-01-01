package com.kartier.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.fake.PiecesIdentite;
import com.kartier.application.port.in.SoumettreKycUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.kyc.DocumentKyc;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.PagesHttp;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours KYC (#8) sur l'application complète : vrais jetons JWT, filtre et règles de sécurité, contrôleurs, use
 * cases, PostgreSQL migré par Flyway, notifications in-app, et pièces écrites chiffrées dans un répertoire temporaire
 * propre à ce test. On y vérifie ce qu'aucun test isolé ne voit : le fichier sur le disque porte bien la clé
 * enregistrée en base, l'ancien fichier disparaît à la resoumission, et un fichier écrit dans une transaction annulée
 * ne reste pas.
 */
@SpringBootTest
@AutoConfigureMockMvc
class KycParcoursIT extends AvecPostgresReel {

    private static final Path REPERTOIRE = repertoireTemporaire();

    @DynamicPropertySource
    static void configuration(DynamicPropertyRegistry proprietes) {
        proprietes.add("kartier.jwt.secret", () -> base64Aleatoire(48));
        proprietes.add("kartier.kyc.repertoire", REPERTOIRE::toString);
        proprietes.add("kartier.kyc.cle-chiffrement", () -> base64Aleatoire(32));
    }

    @AfterAll
    static void nettoyer() throws IOException {
        try (Stream<Path> chemins = Files.walk(REPERTOIRE.getParent())) {
            chemins.sorted(Comparator.reverseOrder()).forEach(chemin -> chemin.toFile().delete());
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private SoumettreKycUseCase soumettreKycUseCase;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Acteur prestataire;
    private Acteur autrePrestataire;
    private Acteur client;
    private Acteur admin;

    @BeforeEach
    void donnees() {
        prestataire = acteur(UserRole.PRESTATAIRE);
        autrePrestataire = acteur(UserRole.PRESTATAIRE);
        client = acteur(UserRole.CLIENT);
        admin = acteur(UserRole.ADMIN);
    }

    @Test
    @DisplayName("soumission, refus motivé, resoumission, validation : seuls les bons acteurs agissent, un seul fichier à la fois")
    void parcoursComplet() throws Exception {
        statut(prestataire).andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("NOT_SUBMITTED"));
        Set<Path> avant = fichiers();

        soumettre(client, "cni.png", PiecesIdentite.png()).andExpect(status().isForbidden());
        soumettre(admin, "cni.png", PiecesIdentite.png()).andExpect(status().isForbidden());
        soumettre(prestataire, "cni.jpg", PiecesIdentite.executable()).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Format non accepté : la pièce d'identité doit être une image JPEG ou PNG, ou un PDF"));
        soumettre(prestataire, "cni.png", new byte[0]).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Le document est vide"));
        soumettre(prestataire, "cni.png", PiecesIdentite.png((int) DocumentKyc.TAILLE_MAX_OCTETS + 1))
            .andExpect(status().isPayloadTooLarge());
        assertThat(fichiers()).as("aucun fichier écrit pour une soumission refusée").isEqualTo(avant);
        assertThat(cleEnBase(prestataire)).isNull();

        byte[] png = PiecesIdentite.png();
        soumettre(prestataire, "../../evadee.png", png).andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("PENDING"))
            .andExpect(jsonPath("$.typeDocument").value("PNG"))
            .andExpect(jsonPath("$.cleDocument").doesNotExist());
        String premiereCle = cleEnBase(prestataire);
        assertThat(UUID.fromString(premiereCle).toString()).isEqualTo(premiereCle);
        assertThat(nouveauxFichiers(avant)).containsExactly(REPERTOIRE.resolve(premiereCle));
        byte[] surDisque = Files.readAllBytes(REPERTOIRE.resolve(premiereCle));
        assertThat(contient(surDisque, Arrays.copyOf(png, 8))).as("pièce en clair sur le disque").isFalse();
        assertThat(Files.exists(REPERTOIRE.getParent().resolve("evadee.png"))).isFalse();
        assertThat(Files.exists(REPERTOIRE.resolve("evadee.png"))).isFalse();

        soumettre(prestataire, "autre.png", PiecesIdentite.jpeg()).andExpect(status().isConflict());
        assertThat(nouveauxFichiers(avant)).containsExactly(REPERTOIRE.resolve(premiereCle));

        document(autrePrestataire, prestataire).andExpect(status().isForbidden());
        document(client, prestataire).andExpect(status().isForbidden());
        document(prestataire, prestataire).andExpect(status().isForbidden());
        decider(autrePrestataire, prestataire, "{\"statut\": \"APPROVED\"}").andExpect(status().isForbidden());
        decider(prestataire, prestataire, "{\"statut\": \"APPROVED\"}").andExpect(status().isForbidden());
        decider(admin, prestataire, "{\"statut\": \"REJECTED\"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Le motif est obligatoire pour refuser une pièce d'identité"));

        // La file est partagée avec les autres tests et paginée (#32) : lue en entier, page après page.
        assertThat(PagesHttp.toutes(mvc, json, "/api/v1/admin/kyc", admin.jeton()).stream()
            .filter(dossier -> dossier.get("prestataireId").asText().equals(prestataire.id().toString()))
            .map(dossier -> dossier.get("statut").asText())).containsExactly("PENDING");
        document(admin, prestataire).andExpect(status().isOk())
            .andExpect(content().contentType("image/png"))
            .andExpect(content().bytes(png));

        decider(admin, prestataire, "{\"statut\": \"REJECTED\", \"motif\": \"Photo floue\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("REJECTED"))
            .andExpect(jsonPath("$.decidePar").value(admin.id().toString()));
        statut(prestataire).andExpect(jsonPath("$.statut").value("REJECTED"))
            .andExpect(jsonPath("$.motifRefus").value("Photo floue"));

        byte[] pdf = PiecesIdentite.pdf();
        soumettre(prestataire, "cni.pdf", pdf).andExpect(status().isOk()).andExpect(jsonPath("$.typeDocument").value("PDF"));
        String secondeCle = cleEnBase(prestataire);
        assertThat(secondeCle).isNotEqualTo(premiereCle);
        assertThat(nouveauxFichiers(avant)).as("l'ancienne pièce est effacée après la resoumission")
            .containsExactly(REPERTOIRE.resolve(secondeCle));

        decider(admin, prestataire, "{\"statut\": \"APPROVED\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("APPROVED"));
        statut(prestataire).andExpect(jsonPath("$.statut").value("APPROVED"));
        soumettre(prestataire, "cni.png", PiecesIdentite.png()).andExpect(status().isConflict());
        decider(admin, prestataire, "{\"statut\": \"REJECTED\", \"motif\": \"Après coup\"}").andExpect(status().isConflict());
        document(admin, prestataire).andExpect(status().isOk())
            .andExpect(content().contentType("application/pdf"))
            .andExpect(content().bytes(pdf));

        assertThat(notificationsDe(prestataire)).containsExactly("Pièce d'identité refusée", "Identité vérifiée");
        assertThat(notificationsDe(admin)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT verifie FROM users WHERE id = ?", Boolean.class, prestataire.id()))
            .as("la validation KYC ne touche pas au badge « vérifié » (indépendant jusqu'à #38)").isFalse();
    }

    @Test
    @DisplayName("transaction annulée après l'écriture du fichier : le fichier est supprimé, aucun dossier n'est créé")
    void transactionAnnulee() {
        Set<Path> avant = fichiers();

        new TransactionTemplate(transactionManager).executeWithoutResult(statut -> {
            soumettreKycUseCase.execute(new SoumettreKycUseCase.Command(prestataire.id(), PiecesIdentite.png()));
            assertThat(nouveauxFichiers(avant)).as("écrit pendant la transaction").hasSize(1);
            statut.setRollbackOnly();
        });

        assertThat(nouveauxFichiers(avant)).isEmpty();
        assertThat(cleEnBase(prestataire)).isNull();
    }

    private ResultActions soumettre(Acteur acteur, String nomDeFichier, byte[] contenu) throws Exception {
        return mvc.perform(multipart("/api/v1/prestataires/kyc/submit")
            .file(new MockMultipartFile("document", nomDeFichier, MediaType.IMAGE_JPEG_VALUE, contenu))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions statut(Acteur acteur) throws Exception {
        return mvc.perform(get("/api/v1/prestataires/kyc").header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton()));
    }

    private ResultActions document(Acteur lecteur, Acteur proprietaire) throws Exception {
        return mvc.perform(get("/api/v1/admin/users/{id}/kyc-document", proprietaire.id())
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + lecteur.jeton()));
    }

    private ResultActions decider(Acteur acteur, Acteur proprietaire, String corps) throws Exception {
        return mvc.perform(put("/api/v1/admin/users/{id}/kyc-status", proprietaire.id())
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + acteur.jeton())
            .contentType(MediaType.APPLICATION_JSON)
            .content(corps));
    }

    private String cleEnBase(Acteur acteur) {
        List<String> cles = jdbc.queryForList("SELECT cle_document FROM kyc_dossiers WHERE prestataire_id = ?",
            String.class, acteur.id());
        return cles.isEmpty() ? null : cles.get(0);
    }

    private List<String> notificationsDe(Acteur acteur) {
        return jdbc.queryForList("SELECT titre FROM notifications WHERE user_id = ? ORDER BY created_at, titre",
            String.class, acteur.id());
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private static Set<Path> fichiers() {
        try (Stream<Path> contenu = Files.list(REPERTOIRE)) {
            return contenu.collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> nouveauxFichiers(Set<Path> avant) {
        return fichiers().stream().filter(f -> !avant.contains(f)).sorted().toList();
    }

    private static boolean contient(byte[] botte, byte[] aiguille) {
        for (int i = 0; i + aiguille.length <= botte.length; i++) {
            if (Arrays.equals(botte, i, i + aiguille.length, aiguille, 0, aiguille.length)) {
                return true;
            }
        }
        return false;
    }

    private static Path repertoireTemporaire() {
        try {
            return Files.createDirectories(Files.createTempDirectory("kartier-kyc-it-").resolve("coffre"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String base64Aleatoire(int octets) {
        byte[] valeur = new byte[octets];
        new SecureRandom().nextBytes(valeur);
        return Base64.getEncoder().encodeToString(valeur);
    }

    private record Acteur(UUID id, String jeton) {
    }
}
