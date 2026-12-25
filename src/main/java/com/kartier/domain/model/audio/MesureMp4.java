package com.kartier.domain.model.audio;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Durée d'un fichier M4A : conteneur MPEG-4 (ISO/IEC 14496-12) dont toutes les pistes sont de l'audio AAC.
 *
 * <p>Un lecteur tire la durée de trois structures ; la plus longue est retenue, pour qu'aucune ne fasse passer un
 * fichier plus long que ce qu'il joue :
 * <ul>
 *   <li>l'en-tête du film ({@code moov/mvhd}) : durée et échelle de temps du film ;</li>
 *   <li>la table de temps de chaque piste ({@code stbl/stts}), à l'échelle de son média ({@code mdhd}) : c'est elle
 *       que le lecteur parcourt, échantillon par échantillon ;</li>
 *   <li>la liste de montage de chaque piste ({@code edts/elst}), à l'échelle du film : elle peut répéter le média.</li>
 * </ul>
 * Une durée « inconnue » (tous les bits à 1, permis par la norme) est ignorée.
 *
 * <p>Refusés : boîte tronquée ou de taille invalide, octets hors de toute boîte, {@code ftyp} absent en tête,
 * {@code moov} absent ou en double, MP4 fragmenté ({@code moof}, {@code mvex} : la durée y serait répartie dans des
 * fragments), piste autre qu'audio ({@code hdlr} ≠ {@code soun}), codec autre que l'AAC ({@code mp4a}).
 *
 * <p>Limite assumée : un fichier forgé à la main peut déclarer une table de temps plus courte que les trames AAC
 * qu'il contient ; vérifier chaque trame exigerait de décoder l'AAC. Le risque est borné par la taille maximale.
 */
final class MesureMp4 implements MesureDuree {

    private static final long INCONNUE_32_BITS = 0xFFFF_FFFFL;
    private static final long INCONNUE_64_BITS = -1L;

    @Override
    public Duration mesurer(byte[] f) {
        List<Boite> racine = Boite.lister(f, 0, f.length);
        if (racine.isEmpty() || !racine.get(0).type().equals("ftyp")) {
            throw new AudioIllisible("boîte « ftyp » absente en tête");
        }
        if (presente(racine, "moof")) {
            throw new AudioIllisible("MP4 fragmenté non accepté");
        }
        List<Boite> film = unique(racine, "moov").enfants(f);
        if (presente(film, "mvex")) {
            throw new AudioIllisible("MP4 fragmenté non accepté");
        }
        EnTeteDeDuree enTeteFilm = EnTeteDeDuree.lire(f, unique(film, "mvhd"));
        List<Boite> pistes = film.stream().filter(boite -> boite.type().equals("trak")).toList();
        if (pistes.isEmpty()) {
            throw new AudioIllisible("aucune piste");
        }
        Duration duree = enTeteFilm.duree();
        for (Boite piste : pistes) {
            duree = max(duree, dureeDeLaPiste(f, piste, enTeteFilm.echelle()));
        }
        return duree;
    }

    private static Duration dureeDeLaPiste(byte[] f, Boite trak, long echelleFilm) {
        List<Boite> piste = trak.enfants(f);
        List<Boite> media = unique(piste, "mdia").enfants(f);
        String gestionnaire = Octets.identifiant(f, unique(media, "hdlr").exiger(12).contenu() + 8);
        if (!gestionnaire.equals("soun")) {
            throw new AudioIllisible("piste « " + gestionnaire + " » : seul l'audio est accepté");
        }
        EnTeteDeDuree enTeteMedia = EnTeteDeDuree.lire(f, unique(media, "mdhd"));
        List<Boite> tables = unique(unique(media, "minf").enfants(f), "stbl").enfants(f);
        exigerAac(f, unique(tables, "stsd"));
        Duration duree = Durees.de(sommeDeLaTableDeTemps(f, unique(tables, "stts")), enTeteMedia.echelle());
        Optional<Boite> montage = optionnelle(piste, "edts");
        if (montage.isPresent()) {
            Boite elst = unique(montage.get().enfants(f), "elst");
            duree = max(duree, Durees.de(sommeDeLaListeDeMontage(f, elst), echelleFilm));
        }
        return duree;
    }

    /** {@code stsd} : au moins une description d'échantillons, et toutes du type {@code mp4a} (AAC). */
    private static void exigerAac(byte[] f, Boite stsd) {
        long declarees = Octets.u32be(f, stsd.exiger(8).contenu() + 4);
        List<Boite> entrees = Boite.lister(f, stsd.contenu() + 8, stsd.fin());
        if (declarees == 0 || declarees != entrees.size()) {
            throw new AudioIllisible("description des échantillons invalide");
        }
        for (Boite entree : entrees) {
            if (!entree.type().equals("mp4a")) {
                throw new AudioIllisible("codec « " + entree.type() + " » : seul l'AAC (« mp4a ») est accepté");
            }
        }
    }

    /** {@code stts} : Σ nombre d'échantillons × durée de chacun, à l'échelle du média ; saturée en cas de débordement. */
    private static long sommeDeLaTableDeTemps(byte[] f, Boite stts) {
        long lignes = Octets.u32be(f, stts.exiger(8).contenu() + 4);
        stts.exiger(8 + lignes * 8);
        long somme = 0;
        for (long i = 0; i < lignes; i++) {
            long ligne = stts.contenu() + 8 + i * 8;
            somme = Durees.somme(somme, Durees.produit(Octets.u32be(f, ligne), Octets.u32be(f, ligne + 4)));
        }
        return somme;
    }

    /** {@code elst} : Σ durées des segments, à l'échelle du film ; un segment de durée « inconnue » est ignoré. */
    private static long sommeDeLaListeDeMontage(byte[] f, Boite elst) {
        int version = Octets.u8(f, elst.exiger(8).contenu());
        if (version > 1) {
            throw new AudioIllisible("liste de montage de version inconnue");
        }
        long segments = Octets.u32be(f, elst.contenu() + 4);
        int tailleSegment = version == 1 ? 20 : 12;
        elst.exiger(8 + segments * tailleSegment);
        long somme = 0;
        for (long i = 0; i < segments; i++) {
            long segment = elst.contenu() + 8 + i * tailleSegment;
            long duree = version == 1 ? Octets.u64be(f, segment) : Octets.u32be(f, segment);
            boolean inconnue = version == 1 ? duree == INCONNUE_64_BITS : duree == INCONNUE_32_BITS;
            if (!inconnue) {
                somme = Durees.somme(somme, duree < 0 ? Durees.SATURE : duree);
            }
        }
        return somme;
    }

    private static boolean presente(List<Boite> boites, String type) {
        return boites.stream().anyMatch(boite -> boite.type().equals(type));
    }

    private static Optional<Boite> optionnelle(List<Boite> boites, String type) {
        List<Boite> trouvees = boites.stream().filter(boite -> boite.type().equals(type)).toList();
        if (trouvees.size() > 1) {
            throw new AudioIllisible("boîte « " + type + " » en double");
        }
        return trouvees.stream().findFirst();
    }

    private static Boite unique(List<Boite> boites, String type) {
        return optionnelle(boites, type).orElseThrow(() -> new AudioIllisible("boîte « " + type + " » absente"));
    }

    private static Duration max(Duration a, Duration b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    /** Durée et échelle de temps d'un en-tête {@code mvhd} ou {@code mdhd}, en version 0 (32 bits) ou 1 (64 bits). */
    private record EnTeteDeDuree(long echelle, long unites, boolean inconnue) {

        static EnTeteDeDuree lire(byte[] f, Boite boite) {
            long contenu = boite.contenu();
            int version = Octets.u8(f, boite.exiger(1).contenu());
            EnTeteDeDuree enTete;
            if (version == 0) {
                boite.exiger(20);
                long unites = Octets.u32be(f, contenu + 16);
                enTete = new EnTeteDeDuree(Octets.u32be(f, contenu + 12), unites, unites == INCONNUE_32_BITS);
            } else if (version == 1) {
                boite.exiger(32);
                long unites = Octets.u64be(f, contenu + 24);
                enTete = new EnTeteDeDuree(Octets.u32be(f, contenu + 20), unites < 0 ? Durees.SATURE : unites,
                    unites == INCONNUE_64_BITS);
            } else {
                throw new AudioIllisible("boîte « " + boite.type() + " » de version inconnue");
            }
            if (enTete.echelle() == 0) {
                throw new AudioIllisible("échelle de temps nulle dans « " + boite.type() + " »");
            }
            return enTete;
        }

        Duration duree() {
            return inconnue ? Duration.ZERO : Durees.de(unites, echelle);
        }
    }

    /**
     * Une boîte : son type et ses bornes dans le fichier ({@code contenu} : premier octet après l'en-tête). Les
     * bornes sont vérifiées à la lecture : une boîte ne déborde jamais de son parent.
     */
    private record Boite(String type, long contenu, long fin) {

        static List<Boite> lister(byte[] f, long debut, long fin) {
            List<Boite> boites = new ArrayList<>();
            long position = debut;
            while (position < fin) {
                if (fin - position < 8) {
                    throw new AudioIllisible("boîte tronquée à la position " + position);
                }
                long taille = Octets.u32be(f, position);
                String type = Octets.identifiant(f, position + 4);
                long entete = 8;
                if (taille == 1) {
                    if (fin - position < 16) {
                        throw new AudioIllisible("boîte « " + type + " » tronquée");
                    }
                    taille = Octets.u64be(f, position + 8);
                    entete = 16;
                } else if (taille == 0) {
                    taille = fin - position;
                }
                if (taille < entete || taille > fin - position) {
                    throw new AudioIllisible("boîte « " + type + " » tronquée ou de taille invalide");
                }
                boites.add(new Boite(type, position + entete, position + taille));
                position += taille;
            }
            return boites;
        }

        List<Boite> enfants(byte[] f) {
            return lister(f, contenu, fin);
        }

        /** La boîte contient au moins {@code octets} octets de contenu, sinon elle est tronquée. */
        Boite exiger(long octets) {
            if (octets < 0 || octets > fin - contenu) {
                throw new AudioIllisible("boîte « " + type + " » tronquée");
            }
            return this;
        }
    }
}
