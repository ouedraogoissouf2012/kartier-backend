package com.kartier.domain.exception;

/**
 * L'appelant n'est pas, ou plus, authentifié : identifiants refusés à la connexion, ou jeton qui n'ouvre plus de session
 * (#29). Toutes les sous-classes sont traduites en 401 par la couche web : seule une nouvelle connexion y remédie.
 */
public abstract class AuthentificationRefuseeException extends RefusMetierException {

    protected AuthentificationRefuseeException(CodeRefus code, String message) {
        super(code, message);
    }
}
