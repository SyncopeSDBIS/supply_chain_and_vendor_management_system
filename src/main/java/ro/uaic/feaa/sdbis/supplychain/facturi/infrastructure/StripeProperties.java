package ro.uaic.feaa.sdbis.supplychain.facturi.infrastructure;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.port.IStripeConfigPort;

@Component
@ConfigurationProperties(prefix = "stripe")
public class StripeProperties implements IStripeConfigPort {

    // FIX CODE-SMELL-01 / CRIT-04: Secrets injected via env/config; never hardcoded mock fallbacks.
    private String apiKey = "";
    private String webhookSecret = "";
    private String currency = "eur";
    private boolean simulationMode = false;

    @Autowired(required = false)
    private Environment environment;

    @PostConstruct
    public void validateConfiguration() {
        if (environment != null && environment.acceptsProfiles(Profiles.of("prod"))) {
            if (simulationMode) {
                throw new IllegalStateException(
                        "FATAL [CRIT-04]: stripe.simulation-mode=true este strict interzis in profilul 'prod'.");
            }
            if (apiKey == null || apiKey.isBlank() || apiKey.contains("mock_")) {
                throw new IllegalStateException(
                        "FATAL [CRIT-04]: STRIPE_API_KEY valid este obligatoriu in profilul 'prod'.");
            }
            if (webhookSecret == null || webhookSecret.isBlank() || webhookSecret.contains("mock_")) {
                throw new IllegalStateException(
                        "FATAL [CRIT-04]: STRIPE_WEBHOOK_SECRET valid este obligatoriu in profilul 'prod'.");
            }
        }
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getWebhookSecret() {
        return webhookSecret;
    }

    public void setWebhookSecret(String webhookSecret) {
        this.webhookSecret = webhookSecret;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public boolean isSimulationMode() {
        return simulationMode;
    }

    public void setSimulationMode(boolean simulationMode) {
        this.simulationMode = simulationMode;
    }
}
