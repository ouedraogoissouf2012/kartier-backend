package com.kartier.architecture;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

/**
 * « 1 use case = 1 classe = 1 méthode {@code execute()} » (spec §5.1 — S, issue #3).
 *
 * <p>Un use case est une interface de {@code application.port.in} ; son implémentation est une
 * classe de {@code application.service}. Ces règles empêchent le retour des services
 * « fourre-tout » et des use cases qui s'appellent entre eux.
 */
@AnalyzeClasses(packages = "com.kartier", importOptions = ImportOption.DoNotIncludeTests.class)
class UseCaseArchitectureTest {

    private static final String PORTS_ENTRANTS = "com.kartier.application.port.in";
    private static final String SERVICES = "com.kartier.application.service";

    @ArchTest
    static final ArchRule chaque_use_case_expose_une_seule_methode_execute =
        classes().that().resideInAPackage(PORTS_ENTRANTS).and().areInterfaces()
            .should().haveSimpleNameEndingWith("UseCase")
            .andShould(declarerUneSeuleMethodeNommeeExecute())
            .because("un use case est une seule opération métier (spec §5.1 — S)");

    @ArchTest
    static final ArchRule chaque_service_implemente_un_seul_use_case =
        classes().that().resideInAPackage(SERVICES).and().areTopLevelClasses()
            .should(implementerExactementUnUseCase())
            .because("1 use case = 1 classe : pas de service fourre-tout (spec §5.1 — S)");

    @ArchTest
    static final ArchRule aucun_use_case_ne_depend_d_un_autre =
        classes().that().resideInAPackage(SERVICES).and().areTopLevelClasses()
            .should(neDependreNiDUnAutreUseCaseNiDUnAutreService())
            .because("un use case qui en appelle un autre crée un couplage caché : "
                + "la logique commune va dans le domaine ou derrière un port");

    private static ArchCondition<JavaClass> declarerUneSeuleMethodeNommeeExecute() {
        return new ArchCondition<>("déclarer une seule méthode, nommée execute") {
            @Override
            public void check(JavaClass useCase, ConditionEvents events) {
                List<String> methodes = useCase.getMethods().stream()
                    .filter(methode -> !methode.getModifiers().contains(JavaModifier.SYNTHETIC))
                    .map(JavaMethod::getName)
                    .sorted()
                    .toList();
                events.add(new SimpleConditionEvent(useCase, methodes.equals(List.of("execute")),
                    useCase.getName() + " déclare " + methodes + " au lieu de la seule méthode execute"));
            }
        };
    }

    private static ArchCondition<JavaClass> implementerExactementUnUseCase() {
        return new ArchCondition<>("implémenter exactement un use case") {
            @Override
            public void check(JavaClass service, ConditionEvents events) {
                List<String> useCases = useCasesImplementes(service).stream()
                    .map(JavaClass::getSimpleName)
                    .sorted()
                    .toList();
                events.add(new SimpleConditionEvent(service, useCases.size() == 1,
                    service.getName() + " implémente " + useCases.size() + " use case(s) : " + useCases));
            }
        };
    }

    private static ArchCondition<JavaClass> neDependreNiDUnAutreUseCaseNiDUnAutreService() {
        return new ArchCondition<>("ne dépendre d'aucun autre use case ni d'aucun autre service") {
            @Override
            public void check(JavaClass service, ConditionEvents events) {
                Set<JavaClass> siens = useCasesImplementes(service);
                for (Dependency dependance : service.getDirectDependenciesFromSelf()) {
                    JavaClass cible = dependance.getTargetClass();
                    boolean autreUseCase = estUnUseCase(cible) && !siens.contains(cible);
                    boolean autreService = cible.getPackageName().equals(SERVICES) && !estLaMemeClasse(service, cible);
                    if (autreUseCase || autreService) {
                        events.add(SimpleConditionEvent.violated(dependance, dependance.getDescription()));
                    }
                }
            }
        };
    }

    private static Set<JavaClass> useCasesImplementes(JavaClass service) {
        return service.getRawInterfaces().stream()
            .filter(UseCaseArchitectureTest::estUnUseCase)
            .collect(Collectors.toSet());
    }

    private static boolean estUnUseCase(JavaClass classe) {
        return classe.isInterface() && classe.getPackageName().equals(PORTS_ENTRANTS);
    }

    /** La classe elle-même ou l'une de ses classes internes (lambdas, records imbriqués). */
    private static boolean estLaMemeClasse(JavaClass service, JavaClass cible) {
        return cible.getName().equals(service.getName()) || cible.getName().startsWith(service.getName() + "$");
    }
}
