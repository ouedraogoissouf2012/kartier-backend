package com.kartier.domain.exception;

import java.util.Objects;

/**
 * Refus prévisible d'une opération par le domaine ou par un use case (#28) : accès refusé, ressource introuvable, conflit
 * avec l'état d'une ressource, saisie invalide… Son message est rédigé pour l'utilisateur ; son {@link CodeRefus} est
 * stable, pour les clients qui réagissent au cas par cas ou traduisent.
 *
 * <p>Chaque famille (sous-classe abstraite) correspond à un statut HTTP, traduit une seule fois par la couche web : un
 * nouveau cas de refus n'exige pas de nouveau gestionnaire. Une erreur qui n'est pas un refus prévisible (invariant
 * violé, donnée incohérente, panne) n'est pas un {@code RefusMetierException} : elle devient une erreur interne (500),
 * journalisée.
 */
public abstract class RefusMetierException extends RuntimeException {

    private final CodeRefus code;

    protected RefusMetierException(CodeRefus code, String message) {
        super(message);
        this.code = Objects.requireNonNull(code, "code");
    }

    public CodeRefus getCode() {
        return code;
    }
}
