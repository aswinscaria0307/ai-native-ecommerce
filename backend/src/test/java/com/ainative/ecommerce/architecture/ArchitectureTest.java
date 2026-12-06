package com.ainative.ecommerce.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RestController;

/**
 * Module and layer boundaries (constitution §III; plan.md → Testing Approach; tasks.md T023).
 *
 * <p>Only production classes are analysed: test support code (fixtures) may use auth entities
 * and repositories directly.
 *
 * <p>{@code allowEmptyShould(true)} is set only on the controller rules, because no controller
 * exists until US1. Every other rule keeps ArchUnit's default and fails if it matches no classes.
 */
@AnalyzeClasses(packages = "com.ainative.ecommerce", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String BASE = "com.ainative.ecommerce";
    private static final String AUTH = BASE + ".auth..";
    private static final String AUTH_DOMAIN = BASE + ".auth.domain..";
    private static final String AUTH_INFRASTRUCTURE = BASE + ".auth.infrastructure..";
    private static final String COMMON = BASE + ".common..";

    /**
     * Library packages controllers may use, besides the project packages in the allow-list:
     * the Java, Jakarta and Spring frameworks, and the OpenAPI annotations. {@code org.slf4j} is
     * deliberately absent: logging belongs in services (plan.md Approval Record #11, #12).
     */
    private static final List<String> LIBRARY_PACKAGES =
            List.of("java", "javax", "jakarta", "org.springframework", "io.swagger.v3.oas.annotations");

    /** Feature modules. Add each new module here when it is created. */
    private static final String[] FEATURE_MODULES = {AUTH};

    /**
     * Controllers depend only on an allow-list (plan.md → Testing Approach; Phase 2 review,
     * 2026-12-06): their own module's {@code api} (including DTOs) and {@code application}
     * packages, {@code auth.security}, {@code common}, the Java, Jakarta and Spring framework
     * packages, and the OpenAPI annotations. Anything else, such as entities, repositories, another
     * module's services or a logging API, fails.
     */
    @ArchTest
    static final ArchRule controllersDependOnlyOnAllowedPackages = classes()
            .that().areAnnotatedWith(RestController.class)
            .or().areAnnotatedWith(Controller.class)
            .should(dependOnlyOnAllowedPackages())
            .because("controllers delegate to services and exchange DTOs only (constitution §III, §V)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule repositoriesAreNotUsedByControllers = noClasses()
            .that().areAnnotatedWith(RestController.class)
            .or().areAnnotatedWith(Controller.class)
            .should().dependOnClassesThat().areAssignableTo(Repository.class)
            .because("persistence is accessed through services (architecture §7)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule authInternalsAreNotAccessedFromOutsideAuth = noClasses()
            .that().resideOutsideOfPackage(AUTH)
            .should().dependOnClassesThat().resideInAnyPackage(AUTH_DOMAIN, AUTH_INFRASTRUCTURE)
            .because("other modules use the auth module only through its public API (constitution §III)");

    @ArchTest
    static final ArchRule commonDoesNotDependOnFeatureModules = noClasses()
            .that().resideInAPackage(COMMON)
            .should().dependOnClassesThat().resideInAnyPackage(FEATURE_MODULES)
            .because("shared code never depends on business modules (architecture §9)");

    /**
     * No package cycles inside a module (plan.md → Testing Approach; Phase 4 review, 2026-12-07).
     * Each slice is one first-level package of a module, such as {@code auth.api} or
     * {@code auth.application}, including its subpackages. Because every module's packages are
     * sliced the same way, a cycle that crosses modules is reported too.
     */
    @ArchTest
    static final ArchRule noPackageCyclesWithinModules = slices()
            .matching(BASE + ".(*).(*)..")
            .namingSlices("$1.$2")
            .should().beFreeOfCycles()
            .because("layers of a module depend on each other in one direction only (constitution §III)");

    private static ArchCondition<JavaClass> dependOnlyOnAllowedPackages() {
        return new ArchCondition<>("depend only on their module's api and application packages, auth.security, "
                + "common, Java, Jakarta and Spring framework packages, and OpenAPI annotations") {
            @Override
            public void check(JavaClass controller, ConditionEvents events) {
                String module = moduleOf(controller.getPackageName());
                for (Dependency dependency : controller.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass().getBaseComponentType();
                    if (!isAllowedForController(module, target)) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static boolean isAllowedForController(String module, JavaClass target) {
        if (target.isPrimitive()) {
            return true;
        }
        String pkg = target.getPackageName();
        return isInPackage(pkg, module + ".api")
                || isInPackage(pkg, module + ".application")
                || isInPackage(pkg, BASE + ".auth.security")
                || isInPackage(pkg, BASE + ".common")
                || LIBRARY_PACKAGES.stream().anyMatch(library -> isInPackage(pkg, library));
    }

    /** {@code com.ainative.ecommerce.<module>}: the first package level below the base package. */
    private static String moduleOf(String pkg) {
        String rest = pkg.startsWith(BASE + ".") ? pkg.substring(BASE.length() + 1) : "";
        int dot = rest.indexOf('.');
        return BASE + "." + (dot < 0 ? rest : rest.substring(0, dot));
    }

    private static boolean isInPackage(String pkg, String root) {
        return pkg.equals(root) || pkg.startsWith(root + ".");
    }
}
