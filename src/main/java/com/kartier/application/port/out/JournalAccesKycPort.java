package com.kartier.application.port.out;

import com.kartier.domain.model.kyc.StatutKyc;

import java.util.UUID;

/**
 * Journal d'audit du KYC (#8) : qui a lu quelle pièce d'identité, qui a décidé quoi. Le contrat ne transmet que des
 * identifiants techniques : aucune donnée personnelle (nom, email, motif, contenu, clé de stockage) ne peut y entrer.
 */
public interface JournalAccesKycPort {

    void documentConsulte(UUID adminId, UUID prestataireId);

    void decisionPrise(UUID adminId, UUID prestataireId, StatutKyc decision);
}
