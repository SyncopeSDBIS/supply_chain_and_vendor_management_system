package ro.uaic.feaa.sdbis.supplychain.facturi.application.port;

/**
 * Configuration port for Stripe integration in Clean Architecture (FIX ARCH-01).
 * Implementat de StripeProperties in stratul de infrastructura.
 */
public interface IStripeConfigPort {
    String getWebhookSecret();

    default String getApiKey() {
        return "";
    }

    default String getCurrency() {
        return "eur";
    }

    default boolean isSimulationMode() {
        return false;
    }
}
