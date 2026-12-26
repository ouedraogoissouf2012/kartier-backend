package com.kartier.architecture;

import com.kartier.domain.model.User;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Un utilisateur ne se construit champ par champ que dans le domaine (fabriques et méthodes métier de {@link User}) et
 * dans l'adapter de persistance qui le relit en base (#26).
 *
 * <p>Partout ailleurs, une reconstruction manuelle finit par oublier un champ : {@code UpdateProfileService} et
 * {@code ToggleUserActifService} remettaient ainsi « vérifié » à faux, et l'adapter, qui fusionne l'utilisateur entier,
 * l'écrivait tel quel en base. {@link User#builder()} et {@link User#toBuilder()} renvoient tous deux un
 * {@link User.Builder} : la règle porte sur cette classe, ce qui couvre les deux.
 */
@AnalyzeClasses(packages = "com.kartier", importOptions = ImportOption.DoNotIncludeTests.class)
class UtilisateurArchitectureTest {

    @ArchTest
    static final ArchRule seuls_le_domaine_et_la_persistance_construisent_un_utilisateur =
        noClasses().that().resideOutsideOfPackages("com.kartier.domain..", "com.kartier.infrastructure.persistence..")
            .should().dependOnClassesThat().belongToAnyOf(User.Builder.class)
            .because("un use case modifie un utilisateur par une méthode métier de User, qui conserve tous les champs "
                + "qu'elle ne vise pas ; une reconstruction champ par champ en perd (#26)");
}
