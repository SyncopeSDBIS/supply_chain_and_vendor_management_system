package ro.uaic.feaa.sdbis.supplychain.shared.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * DDD stereotype for a business policy (Domain Policy / Strategy).
 * Marks classes implementing configurable decision rules or decision algorithms
 * domain strategies per Strategy Pattern (e.g., PoliticaAprobareComanda, PoliticaAutorizarePlata,
 * AQL Sampling Plan Selection Policy conforming to ISO 2859-1.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DomainPolicy {
    String value() default "";
}
