package com.kartier.domain.exception;

/**
 * Le jeton présenté est authentique et non expiré, mais il ne décrit plus le compte (#29, ADR 0010) : compte réactivé ou
 * désactivé depuis son émission (autre version des jetons), rôle différent, compte inconnu, ou jeton émis avant la version
 * des jetons. 401, {@link CodeRefus#SESSION_REVOQUEE} : le client se reconnecte.
 */
public final class SessionRevoqueeException extends AuthentificationRefuseeException {

    public SessionRevoqueeException() {
        super(CodeRefus.SESSION_REVOQUEE, "Session révoquée : veuillez vous reconnecter");
    }
}
