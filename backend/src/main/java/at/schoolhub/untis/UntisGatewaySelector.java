package at.schoolhub.untis;

import at.schoolhub.common.AppConfig;
import at.schoolhub.untis.client.RealUntisGateway;
import at.schoolhub.untis.mock.MockUntisGateway;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Wählt zur Laufzeit anhand von {@code UNTIS_MODE} zwischen echter Untis-API und Mock. */
@ApplicationScoped
public class UntisGatewaySelector {

    @Inject
    AppConfig config;
    @Inject
    RealUntisGateway real;
    @Inject
    MockUntisGateway mock;

    public UntisGateway get() {
        return config.untis().isMock() ? mock : real;
    }

    public boolean isMock() {
        return config.untis().isMock();
    }
}
