CREATE TABLE conversations (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    demande_id      UUID REFERENCES demandes(id) ON DELETE SET NULL,
    client_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    prestataire_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    UNIQUE(client_id, prestataire_id, demande_id)
);

CREATE TABLE messages (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    auteur_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    contenu         TEXT NOT NULL,
    lu              BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_messages_conversation ON messages(conversation_id);
CREATE INDEX idx_messages_auteur       ON messages(auteur_id);
CREATE INDEX idx_messages_created      ON messages(created_at DESC);
CREATE INDEX idx_conversations_client  ON conversations(client_id);
CREATE INDEX idx_conversations_presta  ON conversations(prestataire_id);
