package com.kartier.integration;

import com.kartier.application.port.in.ToggleUserActifUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.UpdateUserPort;
import com.kartier.domain.model.User;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Une désactivation validée pendant une modification de profil tient (#29). Les écritures d'un utilisateur fusionnent
 * l'entité reconstruite depuis le domaine ({@code UpdateUserPort}) : sans {@code @DynamicUpdate}, la modification de profil
 * réécrivait toutes les colonnes lues au début de sa transaction, remettait {@code actif} à vrai et la version des jetons à
 * l'ancienne, et les jetons révoqués revivaient. Un utilisateur pouvait ainsi défaire sa désactivation en envoyant des
 * {@code PUT /users/me} en continu.
 *
 * <p>L'entrelacement est forcé, sans attente arbitraire : la modification lit le compte dans sa transaction, la désactivation
 * est validée dans une autre (le use case réel, sur un autre fil), puis la modification est enregistrée et validée.
 */
@SpringBootTest
class DesactivationConcurrenteIT extends AvecPostgresReel {

    @DynamicPropertySource
    static void secretJwt(DynamicPropertyRegistry proprietes) {
        byte[] secret = new byte[48];
        new SecureRandom().nextBytes(secret);
        proprietes.add("kartier.jwt.secret", () -> Base64.getEncoder().encodeToString(secret));
    }

    @Autowired
    private LoadUserPort loadUserPort;

    @Autowired
    private UpdateUserPort updateUserPort;

    @Autowired
    private ToggleUserActifUseCase toggleUserActif;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("désactivation validée entre la lecture et l'écriture d'une modification de profil : désactivation et "
        + "nouvelle version des jetons conservées, profil modifié")
    void desactivationPendantUneModificationDeProfil() {
        UUID id = compte();
        Map<String, Object> avant = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", id);

        new TransactionTemplate(transactions).executeWithoutResult(statut -> {
            User lu = loadUserPort.findById(id).orElseThrow();
            CompletableFuture.runAsync(() -> toggleUserActif.execute(id)).orTimeout(30, SECONDS).join();
            updateUserPort.update(lu.modifierProfil("Nom modifié", null, null, null));
        });

        Map<String, Object> apres = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", id);
        assertThat(apres.get("actif")).as("la désactivation n'est pas défaite").isEqualTo(false);
        assertThat(apres.get("version_jetons")).as("les jetons révoqués ne revivent pas")
            .isEqualTo((Integer) avant.get("version_jetons") + 1);
        assertThat(apres.get("nom")).as("la modification de profil est enregistrée").isEqualTo("Nom modifié");
        assertThat(apres.get("verifie")).isEqualTo(avant.get("verifie"));
    }

    @Test
    @DisplayName("modification de profil validée entre la lecture et l'écriture d'une désactivation : profil conservé")
    void modificationDeProfilPendantUneDesactivation() {
        UUID id = compte();

        new TransactionTemplate(transactions).executeWithoutResult(statut -> {
            User lu = loadUserPort.findById(id).orElseThrow();
            CompletableFuture.runAsync(() -> new TransactionTemplate(transactions).executeWithoutResult(autre ->
                updateUserPort.update(loadUserPort.findById(id).orElseThrow().modifierProfil("Nom modifié", null, null, null))))
                .orTimeout(30, SECONDS).join();
            updateUserPort.update(lu.basculerActivation());
        });

        Map<String, Object> apres = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", id);
        assertThat(apres.get("nom")).as("le profil modifié n'est pas écrasé").isEqualTo("Nom modifié");
        assertThat(apres.get("actif")).isEqualTo(false);
    }

    private UUID compte() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role, actif, verifie) VALUES (?, ?, ?, ?, 'CLIENT', TRUE, TRUE)",
            id, "Nom d'origine", id + "@example.test", "!aucune-connexion");
        return id;
    }
}
