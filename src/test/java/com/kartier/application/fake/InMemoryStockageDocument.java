package com.kartier.application.fake;

import com.kartier.application.port.out.StockageDocumentPort;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Stockage de documents en mémoire (substitut LSP de {@code StockageDocumentFichierLocal}) : clé aléatoire attribuée
 * par le stockage, contenu copié. Il n'a pas de transaction : l'annulation d'un enregistrement et le report d'une
 * suppression après validation sont prouvés sur l'adapter réel ({@code StockageDocumentFichierLocalTest}, {@code KycParcoursIT}).
 * Ici, on observe quels appels le use case fait, dans quel ordre.
 */
public class InMemoryStockageDocument implements StockageDocumentPort {

    private final Map<String, byte[]> documents = new LinkedHashMap<>();
    private final List<String> enregistrements = new ArrayList<>();
    private final List<String> lectures = new ArrayList<>();
    private final List<String> suppressions = new ArrayList<>();

    @Override
    public String enregistrer(byte[] contenu) {
        String cle = UUID.randomUUID().toString();
        documents.put(cle, contenu.clone());
        enregistrements.add(cle);
        return cle;
    }

    @Override
    public byte[] lire(String cle) {
        lectures.add(cle);
        byte[] contenu = documents.get(cle);
        if (contenu == null) {
            throw new IllegalStateException("aucun document sous la clé " + cle);
        }
        return contenu.clone();
    }

    @Override
    public void supprimer(String cle) {
        suppressions.add(cle);
        documents.remove(cle);
    }

    /** Dépose un document existant sous une clé donnée (arrange des tests). */
    public void existe(String cle, byte[] contenu) {
        documents.put(cle, contenu.clone());
    }

    public boolean contient(String cle) {
        return documents.containsKey(cle);
    }

    public byte[] contenu(String cle) {
        return documents.get(cle).clone();
    }

    /** Clés attribuées par {@link #enregistrer}, dans l'ordre d'appel. */
    public List<String> enregistrements() {
        return List.copyOf(enregistrements);
    }

    /** Clés lues par {@link #lire}, dans l'ordre d'appel. */
    public List<String> lectures() {
        return List.copyOf(lectures);
    }

    /** Clés reçues par {@link #supprimer}, dans l'ordre d'appel. */
    public List<String> suppressions() {
        return List.copyOf(suppressions);
    }
}
