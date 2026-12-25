package com.kartier.application.fake;

import com.kartier.application.port.out.StockageMessageVocalPort;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Stockage des messages vocaux en mémoire (substitut LSP de {@code StockageMessageVocalFichierLocal}) : clé aléatoire
 * attribuée par le stockage, contenu copié. Il n'a pas de transaction : l'effacement d'un fichier écrit dans une
 * transaction annulée est prouvé sur l'adapter réel ({@code StockageMessageVocalFichierLocalTest},
 * {@code MessagesVocauxParcoursIT}). Ici, on observe quels appels le use case fait.
 */
public class InMemoryStockageMessageVocal implements StockageMessageVocalPort {

    private final Map<String, byte[]> fichiers = new LinkedHashMap<>();
    private final List<String> enregistrements = new ArrayList<>();
    private final List<String> lectures = new ArrayList<>();

    @Override
    public String enregistrer(byte[] contenu) {
        String cle = UUID.randomUUID().toString();
        fichiers.put(cle, contenu.clone());
        enregistrements.add(cle);
        return cle;
    }

    @Override
    public byte[] lire(String cle) {
        lectures.add(cle);
        byte[] contenu = fichiers.get(cle);
        if (contenu == null) {
            throw new IllegalStateException("aucun fichier sous la clé " + cle);
        }
        return contenu.clone();
    }

    /** Dépose un fichier existant sous une clé donnée (arrange des tests). */
    public void existe(String cle, byte[] contenu) {
        fichiers.put(cle, contenu.clone());
    }

    public byte[] contenu(String cle) {
        return fichiers.get(cle).clone();
    }

    /** Clés attribuées par {@link #enregistrer}, dans l'ordre d'appel. */
    public List<String> enregistrements() {
        return List.copyOf(enregistrements);
    }

    /** Clés lues par {@link #lire}, dans l'ordre d'appel. */
    public List<String> lectures() {
        return List.copyOf(lectures);
    }
}
