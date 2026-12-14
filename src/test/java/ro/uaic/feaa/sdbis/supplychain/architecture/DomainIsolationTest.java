package ro.uaic.feaa.sdbis.supplychain.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * ADR-011: Pure Domain Isolation Test.
 * Verifica faptul ca pachetele domain nu depind de Spring, JMS, Stripe sau Straturile exterioare.
 * Allows declarative JSON (Jackson) and XML (JAXB) serialization annotations required by Sprint 4 (Course 7 & 8),
 * precum si artefactele generate la nivel de bytecode de catre hibernate-enhance-maven-plugin.
 */
@AnalyzeClasses(packages = "ro.uaic.feaa.sdbis.supplychain", importOptions = ImportOption.DoNotIncludeTests.class)
public class DomainIsolationTest {

    private static final DescribedPredicate<JavaClass> FORBIDDEN_DEPENDENCIES =
            JavaClass.Predicates.resideInAnyPackage(
                    "org.springframework..",
                    "jakarta.jms..",
                    "com.stripe..",
                    "..infrastructure..",
                    "..presentation..",
                    "..application.."
            ).or(
                    JavaClass.Predicates.resideInAPackage("org.hibernate..")
                            .and(DescribedPredicate.not(
                                    JavaClass.Predicates.resideInAnyPackage(
                                            "org.hibernate.engine..",
                                            "org.hibernate.bytecode..",
                                            "org.hibernate.proxy..",
                                            "org.hibernate.collection..",
                                            "org.hibernate.internal.."
                                    )
                            ))
            ).as("forbidden dependencies (Spring, JMS, Stripe, outer layers, or direct Hibernate APIs)");

    @ArchTest
    static final ArchRule domain_must_not_depend_on_spring_or_infrastructure_frameworks = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat(FORBIDDEN_DEPENDENCIES)
            .because("Domain Layer must remain agnostic of Spring, direct Hibernate APIs, JMS, Stripe, and outer layers (ADR-011).");
}
