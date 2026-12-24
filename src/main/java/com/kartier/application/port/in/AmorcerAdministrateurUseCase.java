package com.kartier.application.port.in;

/**
 * Crée l'administrateur initial, ou réactive un administrateur verrouillé, hors des migrations (#23).
 * N'écrase jamais le mot de passe d'un administrateur actif et ne promeut jamais un compte existant.
 */
public interface AmorcerAdministrateurUseCase {

    record Command(String email, String motDePasse) {}

    enum Resultat { CREE, REACTIVE, DEJA_ACTIF }

    Resultat execute(Command command);
}
