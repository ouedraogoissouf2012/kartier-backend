package com.kartier.domain.model.audio;

import java.time.Duration;
import java.util.Optional;

/**
 * Durée d'un fichier MP3 : MPEG-1, MPEG-2 ou MPEG-2.5 Layer III (ISO/IEC 11172-3 et 13818-3).
 *
 * <p>Les trames sont parcourues une à une, de l'en-tête de l'une au suivant : chacune apporte 1 152 échantillons
 * (MPEG-1) ou 576 (MPEG-2 et 2.5) à la fréquence de son en-tête. Les en-têtes Xing, Info ou VBRI, qui annoncent un
 * nombre de trames, ne sont pas crus ; la trame qui les porte est comptée (au plus 26 ms de surestimation).
 *
 * <p>Avant les trames : zéro, une ou plusieurs étiquettes ID3v2. Après : une étiquette APEv2 puis une étiquette
 * ID3v1, chacune facultative. Entre les deux, rien d'autre que des trames contiguës : des octets étrangers sont
 * refusés, car un lecteur se resynchroniserait au-delà et jouerait des trames que le décompte aurait manquées. Seule
 * la dernière trame peut être tronquée ; elle est alors comptée entière.
 *
 * <p>Refusés aussi : débit libre (longueur de trame impossible à connaître), valeurs réservées, Layer I ou II,
 * fréquence d'échantillonnage qui change en cours de fichier.
 */
final class MesureMp3 implements MesureDuree {

    private static final int[] DEBITS_MPEG1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
    private static final int[] DEBITS_MPEG2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};
    private static final int[] FREQUENCES_MPEG1 = {44_100, 48_000, 32_000};
    private static final int VERSION_MPEG1 = 3;
    private static final int VERSION_MPEG2 = 2;
    private static final int VERSION_RESERVEE = 1;
    private static final int COUCHE_III = 1;
    private static final int TAILLE_ID3V1 = 128;
    private static final int TAILLE_PIED_APE = 32;

    @Override
    public Duration mesurer(byte[] f) {
        long debut = apresLesEtiquettesId3v2(f);
        long fin = avantLesEtiquettesDeFin(f, debut);
        long echantillons = 0;
        int frequence = 0;
        long position = debut;
        while (position < fin) {
            long ici = position;
            Trame trame = trame(f, position, fin)
                .orElseThrow(() -> new AudioIllisible("octets étrangers à une trame à la position " + ici));
            if (frequence == 0) {
                frequence = trame.frequence();
            } else if (frequence != trame.frequence()) {
                throw new AudioIllisible("fréquence d'échantillonnage variable");
            }
            echantillons += trame.echantillons();
            position += trame.longueur();
        }
        if (echantillons == 0) {
            throw new AudioIllisible("aucune trame audio");
        }
        return Durees.de(echantillons, frequence);
    }

    /** Vrai si un en-tête de trame Layer III valide commence le contenu (détection du format sans étiquette). */
    static boolean commenceParUneTrame(byte[] contenu) {
        return contenu != null && trame(contenu, 0, contenu.length).isPresent();
    }

    /**
     * La trame dont l'en-tête est à {@code position}, si ses 4 octets tiennent avant {@code fin} et décrivent une trame
     * Layer III valide.
     */
    private static Optional<Trame> trame(byte[] f, long position, long fin) {
        if (position < 0 || fin - position < 4) {
            return Optional.empty();
        }
        int b1 = Octets.u8(f, position);
        int b2 = Octets.u8(f, position + 1);
        int b3 = Octets.u8(f, position + 2);
        int b4 = Octets.u8(f, position + 3);
        int version = (b2 >>> 3) & 3;
        int couche = (b2 >>> 1) & 3;
        int indiceDebit = b3 >>> 4;
        int indiceFrequence = (b3 >>> 2) & 3;
        boolean valide = b1 == 0xFF && (b2 & 0xE0) == 0xE0
            && version != VERSION_RESERVEE
            && couche == COUCHE_III
            && indiceDebit != 0 && indiceDebit != 15
            && indiceFrequence != 3
            && (b4 & 3) != 2;
        if (!valide) {
            return Optional.empty();
        }
        boolean mpeg1 = version == VERSION_MPEG1;
        int debit = (mpeg1 ? DEBITS_MPEG1 : DEBITS_MPEG2)[indiceDebit] * 1_000;
        int frequence = FREQUENCES_MPEG1[indiceFrequence] >> (mpeg1 ? 0 : version == VERSION_MPEG2 ? 1 : 2);
        int remplissage = (b3 >>> 1) & 1;
        int longueur = (mpeg1 ? 144 : 72) * debit / frequence + remplissage;
        return Optional.of(new Trame(longueur, mpeg1 ? 1_152 : 576, frequence));
    }

    /** Position qui suit les étiquettes ID3v2 de tête : « ID3 », version, drapeaux, taille « synchsafe » (4 × 7 bits). */
    private static long apresLesEtiquettesId3v2(byte[] f) {
        long position = 0;
        while (Octets.commencePar(f, position, "ID3")) {
            int version = Octets.u8(f, position + 3);
            int drapeaux = Octets.u8(f, position + 5);
            if (version < 2 || version > 4) {
                throw new AudioIllisible("étiquette ID3v2 de version inconnue");
            }
            long taille = 0;
            for (int i = 0; i < 4; i++) {
                int septBits = Octets.u8(f, position + 6 + i);
                if ((septBits & 0x80) != 0) {
                    throw new AudioIllisible("taille d'étiquette ID3v2 invalide");
                }
                taille = (taille << 7) | septBits;
            }
            long totale = 10 + taille + ((drapeaux & 0x10) != 0 ? 10 : 0);
            if (totale > f.length - position) {
                throw new AudioIllisible("étiquette ID3v2 plus longue que le fichier");
            }
            position += totale;
        }
        return position;
    }

    /** Position où commencent les étiquettes de fin : APEv2 (pied « APETAGEX »), puis ID3v1 (« TAG », 128 octets). */
    private static long avantLesEtiquettesDeFin(byte[] f, long debut) {
        long fin = f.length;
        if (fin - debut >= TAILLE_ID3V1 && Octets.commencePar(f, fin - TAILLE_ID3V1, "TAG")) {
            fin -= TAILLE_ID3V1;
        }
        if (fin - debut >= TAILLE_PIED_APE && Octets.commencePar(f, fin - TAILLE_PIED_APE, "APETAGEX")) {
            long pied = fin - TAILLE_PIED_APE;
            long taille = Octets.u32le(f, pied + 12);
            boolean avecEnTete = (Octets.u32le(f, pied + 20) & 0x8000_0000L) != 0;
            long totale = taille + (avecEnTete ? TAILLE_PIED_APE : 0);
            if (taille < TAILLE_PIED_APE || totale > fin - debut) {
                throw new AudioIllisible("étiquette APEv2 de taille invalide");
            }
            fin -= totale;
        }
        return fin;
    }

    private record Trame(int longueur, int echantillons, int frequence) {
    }
}
