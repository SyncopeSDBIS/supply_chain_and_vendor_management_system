package ro.uaic.feaa.sdbis.supplychain.shared.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * DDD stereotype for an Application Layer service (Application Service / Use-Case Service).
 * Responsabil de coordonarea fluxurilor de utilizare (Use Cases), managementul tranzacționalității,
 * orchestrarea agregatelor, colaborarea cu repository-urile de domeniu și publicarea
 * evenimentelor de domeniu către Transactional Outbox.
 * Contains no business rules (which belong to aggregates and domain services).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ApplicationService {
    String value() default "";
}
