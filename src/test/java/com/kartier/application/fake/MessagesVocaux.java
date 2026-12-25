package com.kartier.application.fake;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Fichiers audio de test (#12), construits octet par octet : rien n'est versionné. Seule la structure compte pour le
 * serveur (conteneur, en-têtes, tables de temps, en-têtes de trames ou de paquets) : les données audio sont un
 * remplissage sans signification, qu'aucun lecteur ne jouerait.
 *
 * <ul>
 *   <li>{@link #m4a(Duration)} : conteneur MPEG-4 (ISO BMFF), une piste audio AAC ({@code mp4a}) ;</li>
 *   <li>{@link #oggOpus(Duration)} : flux Ogg à un seul codec, Opus, paquets de 20 ms, pré-saut de 20 ms ;</li>
 *   <li>{@link #mp3(Duration)} : étiquette ID3v2 puis trames MPEG-1 Layer III de 24 ms.</li>
 * </ul>
 * Les constructeurs {@link #mp4()}, {@link #ogg()} et {@link #mp3()} produisent les variantes (versions d'en-tête,
 * pistes vidéo, pages découpées, étiquettes de fin…) et les fichiers malformés.
 */
public final class MessagesVocaux {

    private MessagesVocaux() {
    }

    /** M4A d'exactement {@code duree} (à la milliseconde) : échelle de temps 1000, une piste audio. */
    public static byte[] m4a(Duration duree) {
        return mp4().dureeAudio(duree).construire();
    }

    /** Ogg Opus d'exactement {@code duree}, pré-saut déduit ; {@code duree} doit être un multiple de 20 ms. */
    public static byte[] oggOpus(Duration duree) {
        return ogg().paquetsAudio(paquetsDe20ms(duree)).construire();
    }

    /** MP3 d'exactement {@code duree} : trames MPEG-1 de 1152 échantillons à 48 kHz (24 ms) ; multiple de 24 ms. */
    public static byte[] mp3(Duration duree) {
        long millis = duree.toMillis();
        if (millis % 24 != 0) {
            throw new IllegalArgumentException("durée MP3 de test : multiple de 24 ms attendu");
        }
        return mp3().id3v2(64).trames(Mp3.mpeg1(128, 48_000), (int) (millis / 24)).construire();
    }

    /** Un exécutable Windows (en-tête « MZ ») : ce qu'on enverrait en le renommant {@code message.ogg}. */
    public static byte[] executable() {
        byte[] contenu = new byte[4_096];
        contenu[0] = 'M';
        contenu[1] = 'Z';
        contenu[2] = (byte) 0x90;
        return contenu;
    }

    /** Paquet Opus SILK large bande de 20 ms (configuration 9, une trame) suivi de {@code octets} de remplissage. */
    public static byte[] paquetOpus20ms(int octets) {
        byte[] paquet = new byte[1 + octets];
        paquet[0] = (byte) (9 << 3);
        Arrays.fill(paquet, 1, paquet.length, (byte) 0x5A);
        return paquet;
    }

    /**
     * Paquets de 20 ms pour {@code duree} audible avec le pré-saut par défaut ({@link Ogg#PRE_SAUT}, 20 ms) : un paquet
     * de plus, que le pré-saut retranche.
     */
    public static List<byte[]> paquetsDe20ms(Duration duree) {
        long millis = duree.toMillis();
        if (millis % 20 != 0 || duree.toNanos() % 1_000_000 != 0) {
            throw new IllegalArgumentException("durée Opus de test : multiple de 20 ms attendu");
        }
        List<byte[]> paquets = new ArrayList<>();
        for (long i = 0; i < millis / 20 + 1; i++) {
            paquets.add(paquetOpus20ms(12));
        }
        return paquets;
    }

    public static Mp4 mp4() {
        return new Mp4();
    }

    public static Ogg ogg() {
        return new Ogg();
    }

    public static Mp3 mp3() {
        return new Mp3();
    }

    // ------------------------------------------------------------------------------------------------------------
    // MPEG-4 (ISO/IEC 14496-12)
    // ------------------------------------------------------------------------------------------------------------

    /** Conteneur MPEG-4 : {@code ftyp}, {@code moov} (en tête ou après {@code mdat}), {@code mdat}. */
    public static final class Mp4 {

        private int versionMvhd = 0;
        private long echelleFilm = 1_000;
        private long dureeFilm = -1;
        private boolean moovEnTete = false;
        private final List<byte[]> pistes = new ArrayList<>();
        private final List<byte[]> boitesFilmEnPlus = new ArrayList<>();
        private final List<byte[]> boitesRacineEnPlus = new ArrayList<>();
        private byte[] queue = new byte[0];
        private boolean sansFtyp = false;
        private boolean sansMvhd = false;
        private boolean sansMoov = false;
        private boolean mdatJusquALaFin = false;

        /** Une piste audio AAC de {@code duree} à l'échelle 1000, et un film de même durée. */
        public Mp4 dureeAudio(Duration duree) {
            long millis = duree.toMillis();
            dureeFilm = millis;
            return piste(pisteAudio(1_000, new long[][]{{1, millis}}));
        }

        public Mp4 piste(byte[] trak) {
            pistes.add(trak);
            return this;
        }

        public Mp4 versionMvhd(int version) {
            this.versionMvhd = version;
            return this;
        }

        public Mp4 film(long echelle, long duree) {
            this.echelleFilm = echelle;
            this.dureeFilm = duree;
            return this;
        }

        public Mp4 moovEnTete() {
            this.moovEnTete = true;
            return this;
        }

        public Mp4 boiteDansMoov(byte[] boite) {
            boitesFilmEnPlus.add(boite);
            return this;
        }

        public Mp4 boiteRacine(byte[] boite) {
            boitesRacineEnPlus.add(boite);
            return this;
        }

        /** Octets ajoutés après la dernière boîte : hors de toute boîte. */
        public Mp4 queue(byte[] octets) {
            this.queue = octets.clone();
            return this;
        }

        public Mp4 sansFtyp() {
            this.sansFtyp = true;
            return this;
        }

        public Mp4 sansMvhd() {
            this.sansMvhd = true;
            return this;
        }

        public Mp4 sansMoov() {
            this.sansMoov = true;
            return this;
        }

        /** {@code mdat} en dernier, de taille 0 : « jusqu'à la fin du fichier ». */
        public Mp4 mdatJusquALaFin() {
            this.mdatJusquALaFin = true;
            return this;
        }

        public byte[] construire() {
            List<byte[]> contenuMoov = new ArrayList<>();
            if (!sansMvhd) {
                contenuMoov.add(mvhd(versionMvhd, echelleFilm, Math.max(dureeFilm, 0)));
            }
            contenuMoov.addAll(pistes);
            contenuMoov.addAll(boitesFilmEnPlus);
            byte[] moov = boite("moov", contenuMoov.toArray(byte[][]::new));
            byte[] donnees = new byte[2_048];
            Arrays.fill(donnees, (byte) 0x21);
            byte[] mdat = mdatJusquALaFin ? boiteDeTailleZero("mdat", donnees) : boite("mdat", donnees);

            List<byte[]> racine = new ArrayList<>();
            if (!sansFtyp) {
                racine.add(ftyp());
            }
            if (mdatJusquALaFin) {
                if (!sansMoov) {
                    racine.add(moov);
                }
                racine.addAll(boitesRacineEnPlus);
                racine.add(mdat);
            } else if (moovEnTete) {
                if (!sansMoov) {
                    racine.add(moov);
                }
                racine.add(mdat);
                racine.addAll(boitesRacineEnPlus);
            } else {
                racine.add(boite("free", new byte[8]));
                racine.add(mdat);
                if (!sansMoov) {
                    racine.add(moov);
                }
                racine.addAll(boitesRacineEnPlus);
            }
            racine.add(queue);
            return concat(racine.toArray(byte[][]::new));
        }

        public static byte[] ftyp() {
            return boite("ftyp", ascii("M4A "), u32(0x200), ascii("M4A "), ascii("isom"), ascii("iso2"));
        }

        public static byte[] mvhd(int version, long echelle, long duree) {
            byte[] corps = version == 1
                ? concat(u64(0), u64(0), u32(echelle), u64(duree), new byte[80])
                : concat(u32(0), u32(0), u32(echelle), u32(duree), new byte[80]);
            return boitePleine("mvhd", version, corps);
        }

        /**
         * Piste audio AAC : {@code tkhd}, {@code mdia} ({@code mdhd}, {@code hdlr soun}, {@code minf/stbl} avec un
         * {@code stsd mp4a} et la table {@code stts} donnée : chaque ligne vaut {nombre d'échantillons, durée de
         * chacun}).
         */
        public static byte[] pisteAudio(long echelle, long[][] stts) {
            return piste("soun", "mp4a", echelle, 0, stts, null);
        }

        public static byte[] piste(String gestionnaire, String entree, long echelle, int versionMdhd, long[][] stts,
                                   byte[] edts) {
            long echantillons = Arrays.stream(stts).mapToLong(ligne -> ligne[0]).sum();
            long dureeMedia = Arrays.stream(stts).mapToLong(ligne -> ligne[0] * ligne[1]).sum();
            byte[] stbl = boite("stbl",
                stsd(entree),
                sttsBoite(stts),
                boitePleine("stsz", 0, concat(u32(0), u32(echantillons))),
                boitePleine("stsc", 0, u32(0)),
                boitePleine("stco", 0, u32(0)));
            byte[] minf = boite("minf", boitePleine("smhd", 0, new byte[4]), stbl);
            byte[] mdia = boite("mdia", mdhd(versionMdhd, echelle, dureeMedia), hdlr(gestionnaire), minf);
            List<byte[]> trak = new ArrayList<>();
            trak.add(boitePleine("tkhd", 0, new byte[80]));
            if (edts != null) {
                trak.add(edts);
            }
            trak.add(mdia);
            return boite("trak", trak.toArray(byte[][]::new));
        }

        public static byte[] mdhd(int version, long echelle, long duree) {
            byte[] corps = version == 1
                ? concat(u64(0), u64(0), u32(echelle), u64(duree), new byte[4])
                : concat(u32(0), u32(0), u32(echelle), u32(duree), new byte[4]);
            return boitePleine("mdhd", version, corps);
        }

        public static byte[] hdlr(String gestionnaire) {
            return boitePleine("hdlr", 0, concat(u32(0), ascii(gestionnaire), new byte[12], new byte[]{'s', 0}));
        }

        public static byte[] stsd(String... entrees) {
            List<byte[]> boites = new ArrayList<>();
            boites.add(u32(entrees.length));
            for (String entree : entrees) {
                // AudioSampleEntry : 6 réservés, index de référence, 8 réservés, canaux, taille, 4 réservés, fréquence.
                boites.add(boite(entree, new byte[6], u16(1), new byte[8], u16(1), u16(16), new byte[4], u32(44_100L << 16)));
            }
            return boitePleine("stsd", 0, concat(boites.toArray(byte[][]::new)));
        }

        public static byte[] sttsBoite(long[][] lignes) {
            List<byte[]> corps = new ArrayList<>();
            corps.add(u32(lignes.length));
            for (long[] ligne : lignes) {
                corps.add(u32(ligne[0]));
                corps.add(u32(ligne[1]));
            }
            return boitePleine("stts", 0, concat(corps.toArray(byte[][]::new)));
        }

        /** Liste de montage : chaque segment vaut {durée à l'échelle du film, début dans le média}. */
        public static byte[] edts(int version, long[]... segments) {
            List<byte[]> corps = new ArrayList<>();
            corps.add(u32(segments.length));
            for (long[] segment : segments) {
                corps.add(version == 1 ? u64(segment[0]) : u32(segment[0]));
                corps.add(version == 1 ? u64(segment[1]) : u32(segment[1]));
                corps.add(u32(0x0001_0000));
            }
            return boite("edts", boitePleine("elst", version, concat(corps.toArray(byte[][]::new))));
        }

        public static byte[] boite(String type, byte[]... contenus) {
            byte[] contenu = concat(contenus);
            return concat(u32(8L + contenu.length), ascii(type), contenu);
        }

        /** Boîte de taille codée sur 64 bits (champ de taille = 1). */
        public static byte[] boiteLongue(String type, byte[]... contenus) {
            byte[] contenu = concat(contenus);
            return concat(u32(1), ascii(type), u64(16L + contenu.length), contenu);
        }

        public static byte[] boiteDeTailleZero(String type, byte[] contenu) {
            return concat(u32(0), ascii(type), contenu);
        }

        public static byte[] boitePleine(String type, int version, byte[] corps) {
            return boite(type, new byte[]{(byte) version, 0, 0, 0}, corps);
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // Ogg (RFC 3533) et Opus (RFC 7845, RFC 6716)
    // ------------------------------------------------------------------------------------------------------------

    /** Flux Ogg logique unique : en-tête d'identification, en-tête de commentaires, paquets audio. */
    public static final class Ogg {

        /**
         * Pré-saut par défaut : 960 échantillons (20 ms), compensé par {@link #paquetsDe20ms} ; libopus annonce 312,
         * ce que les tests du pré-saut fixent explicitement.
         */
        public static final int PRE_SAUT = 960;

        private byte[] identification = opusHead(PRE_SAUT);
        private byte[] commentaires = ascii("OpusTags");
        private boolean sansCommentaires = false;
        private List<byte[]> paquetsAudio = new ArrayList<>();
        private int paquetsParPage = 50;
        private int segmentsParPage = 255;

        public Ogg paquetsAudio(List<byte[]> paquets) {
            this.paquetsAudio = new ArrayList<>(paquets);
            return this;
        }

        public Ogg identification(byte[] paquet) {
            this.identification = paquet.clone();
            return this;
        }

        public Ogg commentaires(byte[] paquet) {
            this.commentaires = paquet.clone();
            return this;
        }

        public Ogg sansCommentaires() {
            this.sansCommentaires = true;
            return this;
        }

        public Ogg paquetsParPage(int paquets) {
            this.paquetsParPage = paquets;
            return this;
        }

        /** Limite les valeurs de laçage par page : un paquet plus long se poursuit sur la page suivante. */
        public Ogg segmentsParPage(int segments) {
            this.segmentsParPage = segments;
            return this;
        }

        public byte[] construire() {
            return concat(pages().stream().map(Page::octets).toArray(byte[][]::new));
        }

        /** Les pages, modifiables avant assemblage par {@link #assembler}. */
        public List<Page> pages() {
            List<Page> pages = new ArrayList<>();
            pages.add(Page.de(List.of(identification), 0x02, 0, 0));
            List<byte[]> suivants = new ArrayList<>();
            if (!sansCommentaires) {
                suivants.add(commentaires);
            }
            long granule = 0;
            List<byte[]> lot = new ArrayList<>();
            int seq = 1;
            if (!suivants.isEmpty()) {
                seq = paginer(pages, suivants, 0, seq);
            }
            for (int i = 0; i < paquetsAudio.size(); i++) {
                lot.add(paquetsAudio.get(i));
                if (lot.size() == paquetsParPage || i == paquetsAudio.size() - 1) {
                    granule += lot.size() * 960L;
                    seq = paginer(pages, lot, granule, seq);
                    lot = new ArrayList<>();
                }
            }
            Page derniere = pages.get(pages.size() - 1);
            pages.set(pages.size() - 1, derniere.avecDrapeaux(derniere.drapeaux() | 0x04));
            return pages;
        }

        public static byte[] assembler(List<Page> pages) {
            return concat(pages.stream().map(Page::octets).toArray(byte[][]::new));
        }

        /** Répartit les paquets en pages d'au plus {@code segmentsParPage} valeurs de laçage. */
        private int paginer(List<Page> pages, List<byte[]> paquets, long granule, int seq) {
            List<Integer> lacage = new ArrayList<>();
            ByteArrayOutputStream corps = new ByteArrayOutputStream();
            boolean suite = false;
            for (byte[] paquet : paquets) {
                int reste = paquet.length;
                int position = 0;
                while (true) {
                    int segment = Math.min(255, reste);
                    lacage.add(segment);
                    corps.write(paquet, position, segment);
                    position += segment;
                    reste -= segment;
                    boolean fini = segment < 255;
                    if (lacage.size() == segmentsParPage) {
                        pages.add(new Page(suite ? 0x01 : 0, fini ? granule : -1, 0x4B41_5254, seq++, lacage, corps.toByteArray()));
                        suite = !fini;
                        lacage = new ArrayList<>();
                        corps = new ByteArrayOutputStream();
                    }
                    if (fini) {
                        break;
                    }
                }
            }
            if (!lacage.isEmpty()) {
                pages.add(new Page(suite ? 0x01 : 0, granule, 0x4B41_5254, seq++, lacage, corps.toByteArray()));
            }
            return seq;
        }

        public static byte[] opusHead(int preSaut) {
            return concat(ascii("OpusHead"), new byte[]{1, 1}, u16le(preSaut), u32le(48_000), u16le(0), new byte[]{0});
        }

        public static byte[] vorbisIdentification() {
            return concat(new byte[]{1}, ascii("vorbis"), u32le(0), new byte[]{1}, u32le(44_100), u32le(0), u32le(80_000),
                u32le(0), new byte[]{(byte) 0xB8, 1});
        }
    }

    /** Une page Ogg, avant calcul du CRC (que le serveur ne vérifie pas, voir la PR). */
    public record Page(int drapeaux, long granule, int serie, int sequence, List<Integer> lacage, byte[] corps) {

        static Page de(List<byte[]> paquets, int drapeaux, long granule, int sequence) {
            List<Integer> lacage = new ArrayList<>();
            ByteArrayOutputStream corps = new ByteArrayOutputStream();
            for (byte[] paquet : paquets) {
                int reste = paquet.length;
                do {
                    int segment = Math.min(255, reste);
                    lacage.add(segment);
                    reste -= segment;
                    if (segment < 255) {
                        break;
                    }
                } while (true);
                corps.writeBytes(paquet);
            }
            return new Page(drapeaux, granule, 0x4B41_5254, sequence, lacage, corps.toByteArray());
        }

        public Page avecDrapeaux(int nouveaux) {
            return new Page(nouveaux, granule, serie, sequence, lacage, corps);
        }

        public Page avecSerie(int nouvelle) {
            return new Page(drapeaux, granule, nouvelle, sequence, lacage, corps);
        }

        public Page avecSequence(int nouvelle) {
            return new Page(drapeaux, granule, serie, nouvelle, lacage, corps);
        }

        public byte[] octets() {
            byte[] table = new byte[lacage.size()];
            for (int i = 0; i < table.length; i++) {
                table[i] = (byte) (int) lacage.get(i);
            }
            return concat(ascii("OggS"), new byte[]{0, (byte) drapeaux}, u64le(granule), u32le(serie), u32le(sequence),
                u32le(0), new byte[]{(byte) table.length}, table, corps);
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // MP3 (ISO/IEC 11172-3, 13818-3)
    // ------------------------------------------------------------------------------------------------------------

    /** Fichier MP3 : étiquettes ID3v2 en tête, trames Layer III, étiquettes APEv2 et ID3v1 en fin. */
    public static final class Mp3 {

        private static final int[] DEBITS_MPEG1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
        private static final int[] DEBITS_MPEG2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};

        private final List<byte[]> morceaux = new ArrayList<>();

        /** En-tête de trame MPEG-1 Layer III, sans CRC, mono. */
        public static byte[] mpeg1(int debitKbps, int frequence) {
            return entete(3, indice(DEBITS_MPEG1, debitKbps), indiceFrequence(frequence, 44_100, 48_000, 32_000), 0);
        }

        /** En-tête de trame MPEG-2 Layer III (demi-fréquences). */
        public static byte[] mpeg2(int debitKbps, int frequence) {
            return entete(2, indice(DEBITS_MPEG2, debitKbps), indiceFrequence(frequence, 22_050, 24_000, 16_000), 0);
        }

        /** En-tête de trame MPEG-2.5 Layer III (quarts de fréquences). */
        public static byte[] mpeg25(int debitKbps, int frequence) {
            return entete(0, indice(DEBITS_MPEG2, debitKbps), indiceFrequence(frequence, 11_025, 12_000, 8_000), 0);
        }

        /** En-tête brut : version (0 = 2.5, 2 = 2, 3 = 1), indice de débit, indice de fréquence, remplissage. */
        public static byte[] entete(int version, int indiceDebit, int indiceFrequence, int remplissage) {
            return new byte[]{
                (byte) 0xFF,
                (byte) (0xE0 | (version << 3) | (1 << 1) | 1),
                (byte) ((indiceDebit << 4) | (indiceFrequence << 2) | (remplissage << 1)),
                (byte) 0xC0};
        }

        /** Trame complète : l'en-tête, puis un remplissage jusqu'à la longueur que l'en-tête annonce. */
        public static byte[] trame(byte[] entete) {
            byte[] trame = new byte[longueur(entete)];
            Arrays.fill(trame, (byte) 0x55);
            System.arraycopy(entete, 0, trame, 0, 4);
            return trame;
        }

        /** Longueur annoncée par un en-tête Layer III valide : 144 (MPEG-1) ou 72 × débit / fréquence + remplissage. */
        public static int longueur(byte[] entete) {
            int version = (entete[1] >> 3) & 3;
            int indiceDebit = (entete[2] >> 4) & 0xF;
            int indiceFrequence = (entete[2] >> 2) & 3;
            int remplissage = (entete[2] >> 1) & 1;
            boolean mpeg1 = version == 3;
            int debit = (mpeg1 ? DEBITS_MPEG1 : DEBITS_MPEG2)[indiceDebit] * 1_000;
            int[] base = {44_100, 48_000, 32_000};
            int frequence = base[indiceFrequence] / (mpeg1 ? 1 : version == 2 ? 2 : 4);
            return (mpeg1 ? 144 : 72) * debit / frequence + remplissage;
        }

        public Mp3 id3v2(int tailleCorps) {
            return id3v2(tailleCorps, false);
        }

        /** Étiquette ID3v2.4 de {@code tailleCorps} octets (taille « synchsafe »), avec pied de page si demandé. */
        public Mp3 id3v2(int tailleCorps, boolean piedDePage) {
            byte[] taille = {
                (byte) ((tailleCorps >> 21) & 0x7F), (byte) ((tailleCorps >> 14) & 0x7F),
                (byte) ((tailleCorps >> 7) & 0x7F), (byte) (tailleCorps & 0x7F)};
            byte[] corps = new byte[tailleCorps];
            Arrays.fill(corps, (byte) 0x00);
            morceaux.add(concat(ascii("ID3"), new byte[]{4, 0, (byte) (piedDePage ? 0x10 : 0)}, taille, corps,
                piedDePage ? concat(ascii("3DI"), new byte[]{4, 0, 0x10}, taille) : new byte[0]));
            return this;
        }

        public Mp3 trames(byte[] entete, int nombre) {
            byte[] trame = trame(entete);
            for (int i = 0; i < nombre; i++) {
                morceaux.add(trame);
            }
            return this;
        }

        public Mp3 octets(byte[] octets) {
            morceaux.add(octets.clone());
            return this;
        }

        /** Étiquette ID3v1 : « TAG » et 125 octets, exactement 128 octets en fin de fichier. */
        public Mp3 id3v1() {
            byte[] etiquette = new byte[128];
            Arrays.fill(etiquette, (byte) ' ');
            etiquette[0] = 'T';
            etiquette[1] = 'A';
            etiquette[2] = 'G';
            morceaux.add(etiquette);
            return this;
        }

        /** Étiquette APEv2 avec en-tête et pied de page, et {@code tailleElements} octets d'éléments. */
        public Mp3 apev2(int tailleElements) {
            int taille = tailleElements + 32;
            byte[] entete = concat(ascii("APETAGEX"), u32le(2000), u32le(taille), u32le(1), u32le(0xA000_0000L), new byte[8]);
            byte[] pied = concat(ascii("APETAGEX"), u32le(2000), u32le(taille), u32le(1), u32le(0x8000_0000L), new byte[8]);
            morceaux.add(concat(entete, new byte[tailleElements], pied));
            return this;
        }

        public byte[] construire() {
            return concat(morceaux.toArray(byte[][]::new));
        }

        private static int indice(int[] table, int debitKbps) {
            for (int i = 1; i < table.length; i++) {
                if (table[i] == debitKbps) {
                    return i;
                }
            }
            throw new IllegalArgumentException("débit absent de la table : " + debitKbps);
        }

        private static int indiceFrequence(int frequence, int... frequences) {
            for (int i = 0; i < frequences.length; i++) {
                if (frequences[i] == frequence) {
                    return i;
                }
            }
            throw new IllegalArgumentException("fréquence absente de la table : " + frequence);
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // Octets
    // ------------------------------------------------------------------------------------------------------------

    public static byte[] concat(byte[]... morceaux) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        for (byte[] morceau : morceaux) {
            sortie.writeBytes(morceau);
        }
        return sortie.toByteArray();
    }

    public static byte[] ascii(String texte) {
        return texte.getBytes(StandardCharsets.US_ASCII);
    }

    public static byte[] u16(int valeur) {
        return new byte[]{(byte) (valeur >> 8), (byte) valeur};
    }

    public static byte[] u32(long valeur) {
        return new byte[]{(byte) (valeur >> 24), (byte) (valeur >> 16), (byte) (valeur >> 8), (byte) valeur};
    }

    public static byte[] u64(long valeur) {
        return concat(u32(valeur >>> 32), u32(valeur));
    }

    public static byte[] u16le(int valeur) {
        return new byte[]{(byte) valeur, (byte) (valeur >> 8)};
    }

    public static byte[] u32le(long valeur) {
        return new byte[]{(byte) valeur, (byte) (valeur >> 8), (byte) (valeur >> 16), (byte) (valeur >> 24)};
    }

    public static byte[] u64le(long valeur) {
        return concat(u32le(valeur), u32le(valeur >>> 32));
    }
}
