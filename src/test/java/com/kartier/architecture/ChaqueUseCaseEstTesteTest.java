package com.kartier.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Critère de #3 : « tests unitaires pour chaque use case ». Un service ajouté dans
 * {@code application.service} sans classe {@code <Service>Test} contenant au moins un test
 * fait échouer le build.
 */
class ChaqueUseCaseEstTesteTest {

    private static final String SERVICES = "com.kartier.application.service";

    @Test
    @DisplayName("chaque service de use case a une classe de test unitaire du même nom, avec au moins un test")
    void chaqueServiceASesTests() {
        List<String> services = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(SERVICES)
            .stream()
            .filter(JavaClass::isTopLevelClass)
            .filter(classe -> classe.getPackageName().equals(SERVICES))
            .map(JavaClass::getName)
            .sorted()
            .toList();

        List<String> sansTest = services.stream()
            .filter(service -> !aUneClasseDeTestNonVide(service + "Test"))
            .toList();

        assertThat(services).as("services trouvés").isNotEmpty();
        assertThat(sansTest).as("services sans tests unitaires").isEmpty();
    }

    private static boolean aUneClasseDeTestNonVide(String nom) {
        try {
            Class<?> classeDeTest = Class.forName(nom, false, ChaqueUseCaseEstTesteTest.class.getClassLoader());
            return Arrays.stream(classeDeTest.getDeclaredMethods()).anyMatch(ChaqueUseCaseEstTesteTest::estUnTest);
        } catch (ClassNotFoundException absente) {
            return false;
        }
    }

    private static boolean estUnTest(Method methode) {
        return methode.isAnnotationPresent(Test.class) || methode.isAnnotationPresent(ParameterizedTest.class);
    }
}
