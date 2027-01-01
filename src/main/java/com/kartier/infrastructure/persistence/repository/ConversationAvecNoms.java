package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.ConversationEntity;

/**
 * Une conversation et les noms de ses deux participants, lus par la même instruction SQL (#31 :
 * {@link ConversationJpaRepository#AVEC_NOMS}).
 */
public record ConversationAvecNoms(ConversationEntity conversation, String clientNom, String prestataireNom) {
}
