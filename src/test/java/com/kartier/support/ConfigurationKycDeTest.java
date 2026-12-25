package com.kartier.support;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * Configuration KYC des contextes Spring de test (#8), enregistrée dans {@code src/test/resources/META-INF/spring.factories},
 * donc absente du jar. L'application refuse de démarrer sans {@code KARTIER_KYC_REPERTOIRE} ni
 * {@code KARTIER_KYC_CLE_CHIFFREMENT} ; sans ce complément, chaque test qui démarre l'application complète devrait
 * les fournir lui-même.
 *
 * <p>Valeurs fournies seulement si l'environnement n'en a pas, et avec la priorité la plus basse : un
 * {@code @DynamicPropertySource} (comme dans {@code KycParcoursIT}) ou une variable d'environnement l'emportent. Le
 * répertoire est un dossier temporaire neuf, la clé est tirée au hasard à chaque JVM : aucune clé n'est versionnée.
 */
public class ConfigurationKycDeTest implements EnvironmentPostProcessor {

    private static final String REPERTOIRE = "KARTIER_KYC_REPERTOIRE";
    private static final String CLE = "KARTIER_KYC_CLE_CHIFFREMENT";

    private static final String REPERTOIRE_DE_LA_JVM = repertoireTemporaire();
    private static final String CLE_DE_LA_JVM = cleAleatoire();

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environnement, SpringApplication application) {
        Map<String, Object> valeurs = new HashMap<>();
        if (!environnement.containsProperty(REPERTOIRE)) {
            valeurs.put(REPERTOIRE, REPERTOIRE_DE_LA_JVM);
        }
        if (!environnement.containsProperty(CLE)) {
            valeurs.put(CLE, CLE_DE_LA_JVM);
        }
        environnement.getPropertySources().addLast(new MapPropertySource("configuration-kyc-de-test", valeurs));
    }

    private static String repertoireTemporaire() {
        try {
            return Files.createTempDirectory("kartier-kyc-tests-").toAbsolutePath().toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String cleAleatoire() {
        byte[] cle = new byte[32];
        new SecureRandom().nextBytes(cle);
        return Base64.getEncoder().encodeToString(cle);
    }
}
