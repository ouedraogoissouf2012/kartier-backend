package com.kartier.domain.model.audio;

import java.io.ByteArrayOutputStream;
import java.time.Duration;

/**
 * Durée d'un fichier Ogg (RFC 3533) portant un flux Opus (RFC 7845).
 *
 * <p>Les échantillons sont comptés paquet par paquet : l'octet de configuration de chaque paquet Opus donne la durée
 * de ses trames et leur nombre (RFC 6716 § 3.1 et 3.2), sans décoder l'audio. Le pré-saut annoncé par l'en-tête
 * d'identification est retranché ; la fréquence de sortie d'Opus est toujours 48 kHz. Les positions de granule des
 * pages, écrites par l'encodeur, ne sont pas crues ; la coupe de fin qu'elles peuvent indiquer (au plus une trame)
 * est donc ignorée, ce qui ne peut que surestimer la durée.
 *
 * <p>Refusés : octets hors des pages, page tronquée ou de version inconnue, plusieurs flux logiques (numéros de série
 * différents), pages manquantes ou désordonnées, drapeaux de début, de suite ou de fin incohérents, dernier paquet
 * inachevé, codec autre qu'Opus (Vorbis compris : aucun enregistreur vocal ne le produit, et sa durée ne se compte
 * pas sans analyser son en-tête de configuration), en-têtes Opus absents ou invalides, paquet audio invalide.
 *
 * <p>Le CRC des pages n'est pas vérifié : une page corrompue est comptée alors qu'un lecteur l'ignorerait, ce qui ne
 * peut que surestimer la durée.
 */
final class MesureOggOpus implements MesureDuree {

    private static final int FREQUENCE_OPUS = 48_000;
    private static final int EN_TETE_DE_PAGE = 27;
    private static final int SUITE = 0x01;
    private static final int DEBUT_DE_FLUX = 0x02;
    private static final int FIN_DE_FLUX = 0x04;

    @Override
    public Duration mesurer(byte[] f) {
        Paquets paquets = new Paquets();
        ByteArrayOutputStream paquetEnCours = new ByteArrayOutputStream();
        boolean paquetCommence = false;
        boolean finDeFlux = false;
        long serie = 0;
        long numero = 0;
        long position = 0;
        while (position < f.length) {
            if (finDeFlux) {
                throw new AudioIllisible("page après la fin du flux");
            }
            if (!Octets.commencePar(f, position, "OggS")) {
                throw new AudioIllisible("octets hors d'une page à la position " + position);
            }
            if (f.length - position < EN_TETE_DE_PAGE) {
                throw new AudioIllisible("page tronquée");
            }
            if (Octets.u8(f, position + 4) != 0) {
                throw new AudioIllisible("version de page inconnue");
            }
            int drapeaux = Octets.u8(f, position + 5);
            if ((drapeaux & ~(SUITE | DEBUT_DE_FLUX | FIN_DE_FLUX)) != 0) {
                throw new AudioIllisible("drapeaux de page inconnus");
            }
            long serieDeLaPage = Octets.u32le(f, position + 14);
            if (numero == 0) {
                serie = serieDeLaPage;
            } else if (serieDeLaPage != serie) {
                throw new AudioIllisible("plusieurs flux logiques");
            }
            if (((drapeaux & DEBUT_DE_FLUX) != 0) != (numero == 0)) {
                throw new AudioIllisible("drapeau de début de flux mal placé");
            }
            if (Octets.u32le(f, position + 18) != numero) {
                throw new AudioIllisible("pages manquantes ou désordonnées");
            }
            if (((drapeaux & SUITE) != 0) != paquetCommence) {
                throw new AudioIllisible("drapeau de suite incohérent");
            }
            int segments = Octets.u8(f, position + 26);
            long corps = position + EN_TETE_DE_PAGE + segments;
            if (corps > f.length) {
                throw new AudioIllisible("page tronquée");
            }
            for (int i = 0; i < segments; i++) {
                int lacage = Octets.u8(f, position + EN_TETE_DE_PAGE + i);
                if (corps + lacage > f.length) {
                    throw new AudioIllisible("page tronquée");
                }
                paquetEnCours.write(f, (int) corps, lacage);
                corps += lacage;
                paquetCommence = lacage == 255;
                if (!paquetCommence) {
                    paquets.recevoir(paquetEnCours.toByteArray());
                    paquetEnCours.reset();
                }
            }
            if (numero == 0 && (paquets.recus() != 1 || paquetCommence)) {
                throw new AudioIllisible("la première page doit contenir le seul en-tête d'identification");
            }
            finDeFlux = (drapeaux & FIN_DE_FLUX) != 0;
            position = corps;
            numero++;
        }
        if (paquetCommence) {
            throw new AudioIllisible("dernier paquet inachevé");
        }
        return paquets.duree();
    }

    /** Paquets du flux, dans l'ordre : identification ({@code OpusHead}), commentaires ({@code OpusTags}), audio. */
    private static final class Paquets {

        private long recus;
        private int preSaut;
        private long echantillons;

        void recevoir(byte[] paquet) {
            if (recus == 0) {
                identification(paquet);
            } else if (recus == 1) {
                if (!Octets.commencePar(paquet, 0, "OpusTags")) {
                    throw new AudioIllisible("en-tête « OpusTags » absent");
                }
            } else {
                echantillons += echantillons(paquet);
            }
            recus++;
        }

        long recus() {
            return recus;
        }

        Duration duree() {
            if (recus < 2) {
                throw new AudioIllisible("en-tête « OpusTags » absent");
            }
            return echantillons <= preSaut ? Duration.ZERO : Durees.de(echantillons - preSaut, FREQUENCE_OPUS);
        }

        /** RFC 7845 § 5.1 : « OpusHead », version (majeure 0), canaux, pré-saut (16 bits petit-boutiste)… */
        private void identification(byte[] paquet) {
            if (Octets.commencePar(paquet, 0, "OpusHead")) {
                if (paquet.length < 19) {
                    throw new AudioIllisible("en-tête « OpusHead » incomplet");
                }
                if ((Octets.u8(paquet, 8) >>> 4) != 0) {
                    throw new AudioIllisible("version d'Opus inconnue");
                }
                if (Octets.u8(paquet, 9) == 0) {
                    throw new AudioIllisible("aucun canal audio");
                }
                preSaut = Octets.u16le(paquet, 10);
            } else if (paquet.length > 0 && paquet[0] == 1 && Octets.commencePar(paquet, 1, "vorbis")) {
                throw new AudioIllisible("codec Vorbis non accepté, seul Opus l'est");
            } else {
                throw new AudioIllisible("codec non accepté, seul Opus l'est");
            }
        }

        /**
         * Échantillons (à 48 kHz) d'un paquet Opus, d'après son octet TOC (RFC 6716 § 3.1) : la configuration (5 bits)
         * donne la durée d'une trame, le code (2 bits) leur nombre — 1, 2, ou M annoncé par l'octet suivant.
         */
        private static int echantillons(byte[] paquet) {
            if (paquet.length == 0) {
                throw new AudioIllisible("paquet audio vide");
            }
            int toc = paquet[0] & 0xFF;
            int configuration = toc >>> 3;
            int parTrame;
            if (configuration < 12) {
                parTrame = new int[]{480, 960, 1_920, 2_880}[configuration & 3];
            } else if (configuration < 16) {
                parTrame = new int[]{480, 960}[configuration & 1];
            } else {
                parTrame = new int[]{120, 240, 480, 960}[configuration & 3];
            }
            int trames = switch (toc & 3) {
                case 0 -> 1;
                case 1, 2 -> 2;
                default -> {
                    if (paquet.length < 2) {
                        throw new AudioIllisible("paquet audio sans nombre de trames");
                    }
                    int annoncees = paquet[1] & 0x3F;
                    if (annoncees == 0) {
                        throw new AudioIllisible("paquet audio sans trame");
                    }
                    yield annoncees;
                }
            };
            int total = trames * parTrame;
            if (total > 5_760) {
                throw new AudioIllisible("paquet audio de plus de 120 ms");
            }
            return total;
        }
    }
}
