package com.kartier.architecture;

import com.kartier.infrastructure.persistence.repository.DemandeJpaRepository;
import com.kartier.web.controller.UserController;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

/**
 * Règles de dépendance de l'architecture hexagonale (spec §5.1, issues #2 et #3).
 * Elles échouent au build dès qu'une couche dépend d'une couche qu'elle ne doit pas connaître.
 */
@AnalyzeClasses(packages = "com.kartier", importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalArchitectureTest {

    @ArchTest
    static final ArchRule le_domaine_ne_depend_que_de_java_et_de_lui_meme =
        classes().that().resideInAPackage("com.kartier.domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "com.kartier.domain..")
            .because("le domaine ne connaît ni Spring, ni JPA, ni aucun framework (spec §5.1 — D)");

    @ArchTest
    static final ArchRule l_application_ne_depend_pas_des_adapters =
        noClasses().that().resideInAPackage("com.kartier.application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "com.kartier.infrastructure..",
                "com.kartier.web..",
                "com.kartier.bootstrap..")
            .because("les use cases dépendent de ports, jamais des implémentations (spec §5.1 — O, D)");

    /**
     * Les contrôleurs ne parlent qu'aux use cases et au domaine : ni repository, ni entité JPA.
     *
     * <p><b>Dette tracée (#27)</b> : {@code GET /users/me/stats} lit encore {@link DemandeJpaRepository}
     * depuis {@link UserController}. Ses indicateurs comptent des statuts qui n'existent pas et
     * doivent être redéfinis avant d'être portés par un use case ; l'exception ci-dessous est
     * à supprimer avec #27.
     */
    @ArchTest
    static final ArchRule le_web_ne_passe_que_par_les_use_cases =
        layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Web").definedBy("com.kartier.web..")
            .layer("Application").definedBy("com.kartier.application..")
            .layer("Domaine").definedBy("com.kartier.domain..")
            .layer("Infrastructure").definedBy("com.kartier.infrastructure..")
            .layer("Bootstrap").definedBy("com.kartier.bootstrap..")
            .whereLayer("Web").mayOnlyAccessLayers("Application", "Domaine")
            .ignoreDependency(UserController.class, DemandeJpaRepository.class)
            .because("un contrôleur fait du HTTP ; la logique et la persistance passent par un use case (spec §5.1 — S, D)");
}
