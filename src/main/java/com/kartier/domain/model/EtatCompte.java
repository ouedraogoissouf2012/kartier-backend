package com.kartier.domain.model;

import com.kartier.domain.exception.CompteDesactiveException;
import com.kartier.domain.exception.RefusMetierException;
import com.kartier.domain.exception.SessionRevoqueeException;

import java.util.Objects;

/**
 * Ce que le serveur relit d'un compte à chaque requête authentifiée (#29, ADR 0010) : son activation, son rôle et la version
 * de ses jetons. Un jeton n'ouvre une session que s'il décrit encore le compte : compte actif, même rôle, même version.
 *
 * <p>Toute activation ou désactivation change la version ({@link User#basculerActivation}, {@link User#reactiver}) : les
 * jetons émis avant ne servent plus, y compris après une réactivation.
 */
public record EtatCompte(boolean actif, UserRole role, int versionJetons) {

    public EtatCompte {
        Objects.requireNonNull(role, "role");
        if (versionJetons < 0) {
            throw new IllegalArgumentException("Version des jetons négative : " + versionJetons);
        }
    }

    /**
     * Admet un jeton qui affirme ce rôle et cette version des jetons ; {@code null} : revendication absente ou illisible.
     * L'activation est contrôlée d'abord : le titulaire d'un compte désactivé apprend pourquoi, au lieu d'une invitation à
     * se reconnecter qui échouerait.
     *
     * @throws CompteDesactiveException le compte est désactivé (403)
     * @throws SessionRevoqueeException le jeton ne décrit plus le compte : autre version des jetons ou autre rôle (401)
     */
    public void admettre(UserRole roleDuJeton, Integer versionDuJeton) {
        if (!actif) {
            throw new CompteDesactiveException();
        }
        if (roleDuJeton != role || versionDuJeton == null || versionDuJeton != versionJetons) {
            throw new SessionRevoqueeException();
        }
    }

    /**
     * Le refus que reçoit désormais tout jeton émis avant la version courante : c'est le motif de fermeture des sessions
     * temps réel encore ouvertes avec un tel jeton.
     */
    public RefusMetierException refusDesJetonsAnterieurs() {
        return actif ? new SessionRevoqueeException() : new CompteDesactiveException();
    }
}
