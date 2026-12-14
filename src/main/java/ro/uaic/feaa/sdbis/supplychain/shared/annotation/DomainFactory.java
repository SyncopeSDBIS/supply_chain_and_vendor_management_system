package ro.uaic.feaa.sdbis.supplychain.shared.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * DDD / SOA stereotype for a domain factory (Domain Factory / Entity Service).
 * Responsabil de instanțierea și asamblarea agregatelor complexe sau a entităților
 * ensuring the created object begins in a valid state conforming to invariants.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DomainFactory {
    String value() default "";
}
