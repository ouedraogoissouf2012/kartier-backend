package com.kartier.application.port.out;

import java.util.UUID;

/** Existence d'un quartier désigné dans une saisie (profil, #28) : la base refuserait sinon l'écriture (clé étrangère). */
public interface VerifierQuartierPort {

    boolean existe(UUID quartierId);
}
