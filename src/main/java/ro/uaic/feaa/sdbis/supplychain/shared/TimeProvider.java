package ro.uaic.feaa.sdbis.supplychain.shared;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Centralized time provider supporting time-dependent operations
 * si time-travel testing determinist.
 * Defaults to Europe/Bucharest (EET/EEST) timezone to avoid discrepancies
 * intre containerele configurate pe UTC si serverele de aplicatie/baza de date.
 */
public final class TimeProvider {

    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Europe/Bucharest");
    private static volatile Clock clock = Clock.system(DEFAULT_ZONE);

    private TimeProvider() {}

    public static Clock getClock() {
        return clock;
    }

    public static void setClock(Clock newClock) {
        clock = newClock != null ? newClock : Clock.system(DEFAULT_ZONE);
    }

    public static void reset() {
        clock = Clock.system(DEFAULT_ZONE);
    }

    public static Instant now() {
        return clock.instant();
    }

    public static LocalDate today() {
        return LocalDate.now(clock);
    }
}

