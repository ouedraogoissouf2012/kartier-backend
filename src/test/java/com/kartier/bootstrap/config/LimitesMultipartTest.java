package com.kartier.bootstrap.config;

import com.kartier.domain.model.kyc.DocumentKyc;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.unit.DataSize;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Les limites multipart de {@code application.yml} restent alignées sur la règle du domaine (#8) : un fichier
 * refusé par le conteneur l'est pour la même taille que celle que {@link DocumentKyc} annonce, et une pièce
 * d'identité n'est jamais écrite en clair dans le répertoire temporaire du conteneur.
 */
class LimitesMultipartTest {

    private final Properties configuration = configuration();

    @Test
    @DisplayName("taille maximale d'un fichier = taille maximale d'une pièce d'identité (5 Mio)")
    void tailleMaximaleDuFichier() {
        assertThat(taille("spring.servlet.multipart.max-file-size")).isEqualTo(DocumentKyc.TAILLE_MAX_OCTETS);
    }

    @Test
    @DisplayName("taille maximale d'une requête : la pièce plus l'enveloppe multipart, au plus 1 Mio de marge")
    void tailleMaximaleDeLaRequete() {
        assertThat(taille("spring.servlet.multipart.max-request-size"))
            .isGreaterThan(DocumentKyc.TAILLE_MAX_OCTETS)
            .isLessThanOrEqualTo(DocumentKyc.TAILLE_MAX_OCTETS + DataSize.ofMegabytes(1).toBytes());
    }

    @Test
    @DisplayName("seuil d'écriture sur disque au moins égal à la requête maximale : la pièce reste en mémoire")
    void jamaisEcritEnClairSurLeDisque() {
        assertThat(taille("spring.servlet.multipart.file-size-threshold"))
            .isGreaterThanOrEqualTo(taille("spring.servlet.multipart.max-request-size"));
    }

    private long taille(String propriete) {
        String valeur = configuration.getProperty(propriete);
        assertThat(valeur).as(propriete).isNotBlank();
        return DataSize.parse(valeur).toBytes();
    }

    private static Properties configuration() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        return yaml.getObject();
    }
}
