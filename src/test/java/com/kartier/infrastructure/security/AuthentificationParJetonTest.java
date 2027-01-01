package com.kartier.infrastructure.security;

import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.VerifierSessionUseCase;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.RefusMetierException;
import com.kartier.domain.exception.SessionRevoqueeException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static com.kartier.infrastructure.security.CleJwtTest.secretAleatoire;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Authentification par jeton commune à HTTP et à STOMP (#29) : un jeton authentique n'authentifie que si la vérification de
 * session, relue en base, l'admet ; un jeton illisible ne déclenche aucune lecture.
 */
class AuthentificationParJetonTest {

    private final JwtAdapter jwt = new JwtAdapter(secretAleatoire(48), 3_600_000L);
    private final List<VerifierSessionUseCase.Query> verifications = new ArrayList<>();
    private Supplier<RefusMetierException> refus = () -> null;

    private final AuthentificationParJeton authentification = new AuthentificationParJeton(jwt, query -> {
        verifications.add(query);
        RefusMetierException leve = refus.get();
        if (leve != null) {
            throw leve;
        }
    });

    @Test
    @DisplayName("jeton admis : authentifié, principal = revendications (nom = identifiant), autorité = rôle vérifié en base")
    void jetonAdmis() {
        User yao = Utilisateurs.prestataire(UUID.randomUUID());

        Authentication authentifie = authentification.authentifier(jwt.generateToken(yao)).orElseThrow();

        assertThat(authentifie.isAuthenticated()).isTrue();
        assertThat(authentifie.getName()).isEqualTo(yao.getId().toString());
        assertThat(authentifie.getPrincipal())
            .isEqualTo(new RevendicationsJeton(yao.getId(), UserRole.PRESTATAIRE, yao.getVersionJetons()));
        assertThat(authentifie.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_PRESTATAIRE");
        assertThat(verifications).containsExactly(
            new VerifierSessionUseCase.Query(yao.getId(), UserRole.PRESTATAIRE, yao.getVersionJetons()));
    }

    @Test
    @DisplayName("jeton illisible, d'une autre clé ou expiré : aucune authentification, aucune lecture en base")
    void jetonIllisible() {
        JwtAdapter autreCle = new JwtAdapter(secretAleatoire(48), 3_600_000L);

        assertThat(authentification.authentifier("jeton-invalide")).isEmpty();
        assertThat(authentification.authentifier(autreCle.generateToken(Utilisateurs.client(UUID.randomUUID())))).isEmpty();
        assertThat(verifications).isEmpty();
    }

    @Test
    @DisplayName("compte désactivé ou jeton révoqué : le refus de la vérification remonte, rien n'est authentifié")
    void refusRemonte() {
        String jeton = jwt.generateToken(Utilisateurs.client(UUID.randomUUID()));

        refus = CompteDesactiveException::new;
        assertThatThrownBy(() -> authentification.authentifier(jeton)).isInstanceOf(CompteDesactiveException.class);
        refus = SessionRevoqueeException::new;
        assertThatThrownBy(() -> authentification.authentifier(jeton)).isInstanceOf(SessionRevoqueeException.class);
    }

    @Test
    @DisplayName("revérification d'une session établie : mêmes revendications relues en base, refus remonté")
    void reverification() {
        RevendicationsJeton session = new RevendicationsJeton(UUID.randomUUID(), UserRole.CLIENT, 5);

        authentification.reverifier(session);
        assertThat(verifications).containsExactly(new VerifierSessionUseCase.Query(session.utilisateurId(), UserRole.CLIENT, 5));

        refus = CompteDesactiveException::new;
        assertThatThrownBy(() -> authentification.reverifier(session)).isInstanceOf(CompteDesactiveException.class);
    }
}
