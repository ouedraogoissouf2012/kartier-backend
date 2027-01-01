package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.MessageEntity;

/**
 * Un message et le nom de son auteur, lus par la même instruction SQL (#31 : {@link MessageJpaRepository#AVEC_AUTEUR}).
 */
public record MessageAvecAuteur(MessageEntity message, String auteurNom) {
}
