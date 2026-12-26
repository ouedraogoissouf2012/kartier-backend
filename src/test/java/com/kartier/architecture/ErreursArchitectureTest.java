package com.kartier.architecture;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.RefusMetierException;
import com.kartier.web.config.GlobalExceptionHandler;
import com.kartier.web.dto.response.CodeErreurHttp;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrat des erreurs (#28). Un refus prévisible du domaine est un {@link RefusMetierException}, qui a son gestionnaire
 * dans {@link GlobalExceptionHandler} : il ne peut pas tomber par oubli dans le gestionnaire générique (500). Aucune
 * classe ne lève d'exception générique ({@code RuntimeException}, {@code Exception}, {@code Throwable}) : la cause de #28
 * ({@code new RuntimeException("Utilisateur introuvable")}) ne peut plus revenir.
 */
@AnalyzeClasses(packages = "com.kartier", importOptions = ImportOption.DoNotIncludeTests.class)
class ErreursArchitectureTest {

    private static final String EXCEPTIONS_DU_DOMAINE = "com.kartier.domain.exception";

    @ArchTest
    static final ArchRule toute_exception_du_domaine_est_un_refus_type =
        classes().that().resideInAPackage(EXCEPTIONS_DU_DOMAINE).and().areAssignableTo(Throwable.class)
            .should().beAssignableTo(RefusMetierException.class)
            .because("une exception de domain.exception est un refus prévisible, avec son code et sa famille (statut HTTP), "
                + "traduit par la couche web (#28)");

    @ArchTest
    static final ArchRule aucune_exception_generique =
        NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS
            .because("un refus prévisible est typé (RefusMetierException) ; un invariant violé est une "
                + "IllegalArgumentException ou IllegalStateException, journalisée en erreur interne (#28)");

    @Test
    @DisplayName("chaque refus concret du domaine a un gestionnaire dédié : aucun ne tombe dans le gestionnaire générique (500)")
    void chaqueRefusASonGestionnaire() throws NoSuchMethodException {
        Method generique = GlobalExceptionHandler.class.getMethod("erreurNonPrevue", Exception.class, HttpServletRequest.class);
        ExceptionHandlerMethodResolver resolveur = new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);

        List<Class<?>> refus = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(EXCEPTIONS_DU_DOMAINE)
            .stream()
            .filter(classe -> classe.isAssignableTo(RefusMetierException.class))
            .filter(classe -> !classe.getModifiers().contains(JavaModifier.ABSTRACT))
            .map(JavaClass::reflect)
            .toList();
        Map<String, String> gestionnaires = refus.stream().collect(Collectors.toMap(Class::getSimpleName,
            classe -> resolveur.resolveMethodByExceptionType(classe.asSubclass(Throwable.class)).getName()));

        assertThat(refus).as("refus concrets trouvés").hasSizeGreaterThan(30);
        assertThat(gestionnaires).as("gestionnaire de chaque refus").doesNotContainValue(generique.getName());
    }

    @Test
    @DisplayName("les codes de la couche HTTP et ceux du domaine n'ont aucun nom en commun")
    void codesDisjoints() {
        Set<String> http = Stream.of(CodeErreurHttp.values()).map(Enum::name).collect(Collectors.toSet());
        Set<String> domaine = Stream.of(CodeRefus.values()).map(Enum::name).collect(Collectors.toSet());

        assertThat(http).doesNotContainAnyElementsOf(domaine);
    }
}
