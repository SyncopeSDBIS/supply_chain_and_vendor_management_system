-- ===================================================================
-- V18: Schema Hardening — Primary Keys, Foreign Keys, Optimistic
-- Locking (@Version) & Timestamp Uniformization (TIMESTAMPTZ)
-- Fully compatible across PostgreSQL 16 and H2 (PostgreSQL Mode)
-- ===================================================================

-- 1. Optimistic Locking on User Security Account Entity (FIX AUDIT-SEC-01)
ALTER TABLE securitate_utilizatori ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- 2. Primary Keys for Relational Normalization (FIX AUDIT-INT-01)
ALTER TABLE comenzi_expedieri ALTER COLUMN id SET NOT NULL;
ALTER TABLE comenzi_expedieri ADD CONSTRAINT pk_comenzi_expedieri PRIMARY KEY (id);

ALTER TABLE comenzi_linii ADD CONSTRAINT pk_comenzi_linii PRIMARY KEY (comanda_id, linie_idx);
ALTER TABLE facturi_linii ADD CONSTRAINT pk_facturi_linii PRIMARY KEY (factura_id, linie_idx);
ALTER TABLE facturi_nir_linii ADD CONSTRAINT pk_facturi_nir_linii PRIMARY KEY (nir_id, linie_idx);

-- 3. Foreign Key Constraints across Aggregate Components & Bounded Contexts (FIX AUDIT-INT-02)
ALTER TABLE comenzi_expedieri_loturi 
    ADD CONSTRAINT fk_expedieri_loturi_exp FOREIGN KEY (expediere_id) REFERENCES comenzi_expedieri(id) ON DELETE CASCADE;

ALTER TABLE comenzi_expedieri_loturi 
    ADD CONSTRAINT fk_expedieri_loturi_lot FOREIGN KEY (lot_id) REFERENCES comenzi_loturi(id_val) ON DELETE CASCADE;

ALTER TABLE calitate_inspectii 
    ADD CONSTRAINT fk_inspectii_inspector FOREIGN KEY (inspector_id) REFERENCES calitate_inspectori(id) ON DELETE SET NULL;

ALTER TABLE calitate_inspectii 
    ADD CONSTRAINT fk_inspectii_furnizor FOREIGN KEY (furnizor_id) REFERENCES calitate_furnizori(id_val) ON DELETE CASCADE;

ALTER TABLE calitate_inspectii 
    ADD CONSTRAINT fk_inspectii_comanda FOREIGN KEY (comanda_id) REFERENCES comenzi_aprovizionare(id_val) ON DELETE CASCADE;

ALTER TABLE calitate_inspectii 
    ADD CONSTRAINT fk_inspectii_lot FOREIGN KEY (lot_id) REFERENCES comenzi_loturi(id_val) ON DELETE CASCADE;

ALTER TABLE calitate_ncr 
    ADD CONSTRAINT fk_ncr_inspectie FOREIGN KEY (inspectie_id) REFERENCES calitate_inspectii(id_inspectie) ON DELETE CASCADE;

ALTER TABLE calitate_ncr 
    ADD CONSTRAINT fk_ncr_furnizor FOREIGN KEY (furnizor_id) REFERENCES calitate_furnizori(id_val) ON DELETE CASCADE;

ALTER TABLE calitate_ncr 
    ADD CONSTRAINT fk_ncr_lot FOREIGN KEY (lot_id) REFERENCES comenzi_loturi(id_val) ON DELETE CASCADE;

ALTER TABLE comenzi_aprovizionare 
    ADD CONSTRAINT fk_comenzi_furnizor FOREIGN KEY (furnizor_id) REFERENCES calitate_furnizori(id_val);

ALTER TABLE facturi_furnizori 
    ADD CONSTRAINT fk_facturi_furnizor FOREIGN KEY (furnizor_id) REFERENCES calitate_furnizori(id_val);

ALTER TABLE facturi_furnizori 
    ADD CONSTRAINT fk_facturi_comanda FOREIGN KEY (comanda_id) REFERENCES comenzi_aprovizionare(id_val);

ALTER TABLE facturi_nir 
    ADD CONSTRAINT fk_nir_comanda FOREIGN KEY (comanda_id) REFERENCES comenzi_aprovizionare(id_val);

ALTER TABLE facturi_nir_linii 
    ADD CONSTRAINT fk_nir_linii_lot FOREIGN KEY (lot_id) REFERENCES comenzi_loturi(id_val);

-- 4. Timestamp Uniformization: Instant <-> TIMESTAMPTZ (FIX AUDIT-MIN-02)
ALTER TABLE shared_outbox ALTER COLUMN timestamp TYPE TIMESTAMP WITH TIME ZONE;
ALTER TABLE shared_inbox ALTER COLUMN processed_at TYPE TIMESTAMP WITH TIME ZONE;
ALTER TABLE shared_audit_log ALTER COLUMN timestamp TYPE TIMESTAMP WITH TIME ZONE;
ALTER TABLE shared_audit_log_archive ALTER COLUMN timestamp TYPE TIMESTAMP WITH TIME ZONE;
