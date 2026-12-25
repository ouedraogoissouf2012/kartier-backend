package com.kartier.domain.model.kyc;

import com.kartier.domain.exception.DocumentKycInvalideException;
import com.kartier.domain.exception.DocumentKycTropVolumineuxException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Contrôles d'une pièce d'identité envoyée (#8) : non vide, au plus 5 Mio, format réel JPEG, PNG ou PDF. */
class DocumentKycTest {

    private static final byte[] SIGNATURE_PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    @Test
    @DisplayName("la taille maximale est de 5 Mio (5 × 1024 × 1024 octets)")
    void tailleMaximale() {
        assertThat(DocumentKyc.TAILLE_MAX_OCTETS).isEqualTo(5L * 1024 * 1024);
    }

    @Test
    @DisplayName("pièce valide : le type vient des octets, la taille est celle du contenu")
    void pieceValide() {
        byte[] contenu = png(1_000);

        DocumentKyc document = DocumentKyc.depuis(contenu);

        assertThat(document.type()).isEqualTo(TypeDocumentKyc.PNG);
        assertThat(document.taille()).isEqualTo(1_000);
        assertThat(document.contenu()).isEqualTo(contenu);
    }

    @Test
    @DisplayName("exactement 5 Mio : acceptée")
    void exactementLaTailleMaximale() {
        DocumentKyc document = DocumentKyc.depuis(png((int) DocumentKyc.TAILLE_MAX_OCTETS));

        assertThat(document.taille()).isEqualTo(DocumentKyc.TAILLE_MAX_OCTETS);
    }

    @Test
    @DisplayName("un octet de plus que 5 Mio : refusée comme trop volumineuse, avant toute détection de format")
    void unOctetDeTrop() {
        byte[] tropGros = new byte[(int) DocumentKyc.TAILLE_MAX_OCTETS + 1];

        assertThatThrownBy(() -> DocumentKyc.depuis(tropGros))
            .isInstanceOf(DocumentKycTropVolumineuxException.class)
            .hasMessage("Le document dépasse la taille maximale de 5 Mo");
    }

    @Test
    @DisplayName("une pièce trop volumineuse est aussi une pièce invalide (même famille d'erreurs)")
    void tropVolumineuseEstInvalide() {
        assertThat(new DocumentKycTropVolumineuxException()).isInstanceOf(DocumentKycInvalideException.class);
    }

    @Test
    @DisplayName("contenu vide : refusé avec un message qui le dit")
    void contenuVide() {
        assertThatThrownBy(() -> DocumentKyc.depuis(new byte[0]))
            .isExactlyInstanceOf(DocumentKycInvalideException.class)
            .hasMessage("Le document est vide");
    }

    @Test
    @DisplayName("contenu absent : refusé comme vide")
    void contenuAbsent() {
        assertThatThrownBy(() -> DocumentKyc.depuis(null))
            .isExactlyInstanceOf(DocumentKycInvalideException.class)
            .hasMessage("Le document est vide");
    }

    @Test
    @DisplayName("format non reconnu (exécutable) : refusé en nommant les formats acceptés")
    void formatNonAccepte() {
        byte[] executable = {'M', 'Z', (byte) 0x90, 0x00, 0x03, 0x00};

        assertThatThrownBy(() -> DocumentKyc.depuis(executable))
            .isExactlyInstanceOf(DocumentKycInvalideException.class)
            .hasMessage("Format non accepté : la pièce d'identité doit être une image JPEG ou PNG, ou un PDF");
    }

    @Test
    @DisplayName("le contenu est copié : modifier le tableau d'origine ou celui renvoyé ne change pas la pièce")
    void copieDefensive() {
        byte[] contenu = png(64);
        DocumentKyc document = DocumentKyc.depuis(contenu);

        contenu[10] = 42;
        document.contenu()[11] = 43;

        assertThat(document.contenu()).isEqualTo(png(64));
    }

    @Test
    @DisplayName("relu depuis le stockage : type enregistré repris tel quel, sans nouveau contrôle de taille")
    void reluSansControle() {
        byte[] ancienPlusGros = png((int) DocumentKyc.TAILLE_MAX_OCTETS + 10);

        DocumentKyc relu = DocumentKyc.relu(ancienPlusGros, TypeDocumentKyc.PNG);

        assertThat(relu.type()).isEqualTo(TypeDocumentKyc.PNG);
        assertThat(relu.taille()).isEqualTo(ancienPlusGros.length);
        assertThat(relu.contenu()).isEqualTo(ancienPlusGros);
    }

    private static byte[] png(int taille) {
        byte[] contenu = new byte[taille];
        Arrays.fill(contenu, (byte) 7);
        System.arraycopy(SIGNATURE_PNG, 0, contenu, 0, SIGNATURE_PNG.length);
        return contenu;
    }
}
