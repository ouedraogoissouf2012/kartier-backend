package com.kartier.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Règles de dépendance de l'architecture hexagonale (spec §5.1, issue #2).
 * Elles échouent au build dès qu'une couche dépend d'une couche qu'elle ne doit pas connaître.
 *
 * <p>Non couvert ici, faute d'être déjà respecté : les contrôleurs {@code web} qui
 * accèdent directement aux repositories JPA (issue #3). La règle correspondante
 * sera ajoutée avec cette issue.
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
}
