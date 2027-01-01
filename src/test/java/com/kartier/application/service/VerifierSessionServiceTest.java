package com.kartier.application.service;

import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.VerifierSessionUseCase.Query;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.SessionRevoqueeException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chaque requête authentifiée relit l'état du compte (#29) : le jeton ne fait foi ni de l'activation, ni du rôle, ni de sa
 * propre validité au-delà de sa signature. Le substitut en mémoire lit l'état du compte enregistré, comme l'adapter réel.
 */
class VerifierSessionServiceTest {

    private static final UUID ID = UUID.randomUUID();

    private InMemoryUserStore users;
    private VerifierSessionService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserStore();
        service = new VerifierSessionService(users);
    }

    @Test
    @DisplayName("compte actif, jeton à jour (rôle et version du compte) : session admise")
    void sessionAdmise() {
        User yao = Utilisateurs.prestataire(ID);
        users.existe(yao);

        assertThatCode(() -> service.execute(new Query(ID, UserRole.PRESTATAIRE, yao.getVersionJetons())))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("compte désactivé depuis l'émission du jeton : COMPTE_DESACTIVE")
    void compteDesactive() {
        User yao = Utilisateurs.prestataire(ID);
        users.existe(yao.basculerActivation());

        assertThatThrownBy(() -> service.execute(new Query(ID, UserRole.PRESTATAIRE, yao.getVersionJetons())))
            .isInstanceOf(CompteDesactiveException.class)
            .extracting("code").isEqualTo(CodeRefus.COMPTE_DESACTIVE);
    }

    @Test
    @DisplayName("désactivé PUIS réactivé : le jeton d'avant est révoqué, celui d'après est admis")
    void reactivationNeFaitPasRevivreLeJeton() {
        User yao = Utilisateurs.prestataire(ID);
        User reactive = yao.basculerActivation().basculerActivation();
        users.existe(reactive);

        assertThatThrownBy(() -> service.execute(new Query(ID, UserRole.PRESTATAIRE, yao.getVersionJetons())))
            .isInstanceOf(SessionRevoqueeException.class);
        assertThatCode(() -> service.execute(new Query(ID, UserRole.PRESTATAIRE, reactive.getVersionJetons())))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("le rôle fait foi en base : un jeton d'un autre rôle est révoqué")
    void roleDifferent() {
        users.existe(Utilisateurs.client(ID));

        assertThatThrownBy(() -> service.execute(new Query(ID, UserRole.PRESTATAIRE, 2)))
            .isInstanceOf(SessionRevoqueeException.class);
    }

    @Test
    @DisplayName("jeton sans version (émis avant #29) : révoqué")
    void jetonSansVersion() {
        users.existe(Utilisateurs.client(ID));

        assertThatThrownBy(() -> service.execute(new Query(ID, UserRole.CLIENT, null)))
            .isInstanceOf(SessionRevoqueeException.class);
    }

    @Test
    @DisplayName("compte inconnu : révoqué (401), comme une autre version")
    void compteInconnu() {
        users.existe(Utilisateurs.client(ID));

        assertThatThrownBy(() -> service.execute(new Query(UUID.randomUUID(), UserRole.CLIENT, 2)))
            .isInstanceOf(SessionRevoqueeException.class)
            .extracting("code").isEqualTo(CodeRefus.SESSION_REVOQUEE);
    }
}
