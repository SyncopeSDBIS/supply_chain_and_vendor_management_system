-- ============================================================================
-- V26: Enterprise FX Rates Persistence (BNR / ECB Daily Reference History)
-- Stores canonical daily exchange rates normalized to 1 unit of currency = X RON
-- Enables last-known-good offline resilience and historical transaction valuation.
-- ============================================================================

CREATE TABLE IF NOT EXISTS fx_rates (
    id BIGSERIAL PRIMARY KEY,
    rate_date DATE NOT NULL,
    currency_code VARCHAR(3) NOT NULL,
    rate_to_ron NUMERIC(18, 6) NOT NULL,
    multiplier INTEGER NOT NULL DEFAULT 1,
    source VARCHAR(80) NOT NULL,
    fetched_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_fx_rates_date_currency UNIQUE (rate_date, currency_code),
    CONSTRAINT chk_fx_rate_positive CHECK (rate_to_ron > 0),
    CONSTRAINT chk_fx_multiplier_positive CHECK (multiplier > 0)
);

CREATE INDEX IF NOT EXISTS idx_fx_rates_currency_date
    ON fx_rates (currency_code, rate_date DESC);

CREATE INDEX IF NOT EXISTS idx_fx_rates_date
    ON fx_rates (rate_date DESC);
