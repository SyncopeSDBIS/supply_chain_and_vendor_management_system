-- ===================================================================
-- V20: Remediation of Cross-Module Foreign Keys (DDD Decoupling)
-- and Optimistic Locking (@Version) for Lot and Expediere entities
-- Fully compatible across PostgreSQL 16/17 and H2 (PostgreSQL Mode)
-- ===================================================================

-- 1. Optimistic Locking on Lot and Expediere entities (FIX DB-01)
ALTER TABLE comenzi_loturi ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE comenzi_expedieri ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

-- 2. Decouple Bounded Contexts: Remove cross-module physical Foreign Keys (FIX ARCH-01)
-- In DDD modular architecture, aggregates in different bounded contexts reference each other
-- strictly via Value Object IDs, not physical relational database foreign keys.
-- Intra-module foreign keys (within Comenzi, within Calitate, within Facturi) remain intact.

-- Calitate -> Comenzi
ALTER TABLE calitate_inspectii DROP CONSTRAINT IF EXISTS fk_inspectii_comanda;
ALTER TABLE calitate_inspectii DROP CONSTRAINT IF EXISTS fk_inspectii_lot;
ALTER TABLE calitate_ncr DROP CONSTRAINT IF EXISTS fk_ncr_lot;

-- Facturi -> Calitate & Comenzi
ALTER TABLE facturi_furnizori DROP CONSTRAINT IF EXISTS fk_facturi_furnizor;
ALTER TABLE facturi_furnizori DROP CONSTRAINT IF EXISTS fk_facturi_comanda;
ALTER TABLE facturi_nir DROP CONSTRAINT IF EXISTS fk_nir_comanda;
ALTER TABLE facturi_nir_linii DROP CONSTRAINT IF EXISTS fk_nir_linii_lot;
