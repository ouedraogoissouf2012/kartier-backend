package com.kartier.domain.model.kyc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Détection du type réel d'une pièce d'identité par ses octets magiques (#8). Ni le nom du fichier ni le
 * {@code Content-Type} annoncé n'interviennent : un exécutable renommé en {@code .jpg} reste un exécutable.
 */
class TypeDocumentKycTest {

    static Stream<Arguments> signaturesAcceptees() {
        return Stream.of(
            Arguments.of("JPEG (JFIF)", octets(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F'), TypeDocumentKyc.JPEG),
            Arguments.of("JPEG (Exif)", octets(0xFF, 0xD8, 0xFF, 0xE1, 0x12, 0x34, 'E', 'x', 'i', 'f'), TypeDocumentKyc.JPEG),
            Arguments.of("JPEG minimal", octets(0xFF, 0xD8, 0xFF), TypeDocumentKyc.JPEG),
            Arguments.of("PNG", octets(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D), TypeDocumentKyc.PNG),
            Arguments.of("PNG minimal", octets(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A), TypeDocumentKyc.PNG),
            Arguments.of("PDF", "%PDF-1.7\n%âãÏÓ\n".getBytes(StandardCharsets.ISO_8859_1), TypeDocumentKyc.PDF),
            Arguments.of("PDF minimal", "%PDF-".getBytes(StandardCharsets.US_ASCII), TypeDocumentKyc.PDF));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("signaturesAcceptees")
    @DisplayName("JPEG, PNG et PDF sont reconnus à leur signature")
    void reconnaitLesFormatsAcceptes(String cas, byte[] contenu, TypeDocumentKyc attendu) {
        assertThat(TypeDocumentKyc.detecter(contenu)).contains(attendu);
    }

    static Stream<Arguments> contenusRefuses() {
        return Stream.of(
            Arguments.of("exécutable Windows (MZ) renommé en .jpg", octets('M', 'Z', 0x90, 0x00, 0x03, 0x00, 0x00, 0x00)),
            Arguments.of("exécutable Linux (ELF)", octets(0x7F, 'E', 'L', 'F', 0x02, 0x01, 0x01, 0x00)),
            Arguments.of("archive ZIP", octets('P', 'K', 0x03, 0x04, 0x14, 0x00)),
            Arguments.of("GIF", "GIF89a".getBytes(StandardCharsets.US_ASCII)),
            Arguments.of("SVG (script possible)", "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>".getBytes(StandardCharsets.US_ASCII)),
            Arguments.of("HTML", "<!DOCTYPE html><html>".getBytes(StandardCharsets.US_ASCII)),
            Arguments.of("texte « JPEG »", "JPEG".getBytes(StandardCharsets.US_ASCII)),
            Arguments.of("début de JPEG tronqué (FF D8)", octets(0xFF, 0xD8)),
            Arguments.of("FF D8 suivi d'un octet qui n'est pas FF", octets(0xFF, 0xD8, 0x00, 0xE0)),
            Arguments.of("signature PNG incomplète", octets(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A)),
            Arguments.of("signature PNG altérée au dernier octet", octets(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0B)),
            Arguments.of("« PNG » sans l'octet 0x89", "PNG\r\n\u001a\n".getBytes(StandardCharsets.ISO_8859_1)),
            Arguments.of("« %PDF » sans tiret", "%PDF1.7".getBytes(StandardCharsets.US_ASCII)),
            Arguments.of("PDF précédé d'un octet", " %PDF-1.7".getBytes(StandardCharsets.US_ASCII)),
            Arguments.of("un octet", octets(0xFF)),
            Arguments.of("vide", new byte[0]));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("contenusRefuses")
    @DisplayName("tout autre contenu n'a pas de type accepté, même s'il en imite le début")
    void refuseLesAutresContenus(String cas, byte[] contenu) {
        assertThat(TypeDocumentKyc.detecter(contenu)).isEmpty();
    }

    @Test
    @DisplayName("contenu absent : aucun type")
    void contenuAbsent() {
        assertThat(TypeDocumentKyc.detecter(null)).isEmpty();
    }

    @Test
    @DisplayName("chaque type annonce le type MIME et l'extension du format réel")
    void typeMimeEtExtension() {
        assertThat(TypeDocumentKyc.JPEG.typeMime()).isEqualTo("image/jpeg");
        assertThat(TypeDocumentKyc.JPEG.extension()).isEqualTo("jpg");
        assertThat(TypeDocumentKyc.PNG.typeMime()).isEqualTo("image/png");
        assertThat(TypeDocumentKyc.PNG.extension()).isEqualTo("png");
        assertThat(TypeDocumentKyc.PDF.typeMime()).isEqualTo("application/pdf");
        assertThat(TypeDocumentKyc.PDF.extension()).isEqualTo("pdf");
    }

    private static byte[] octets(int... valeurs) {
        byte[] resultat = new byte[valeurs.length];
        for (int i = 0; i < valeurs.length; i++) {
            resultat[i] = (byte) valeurs[i];
        }
        return resultat;
    }
}
