-- ===================================================================
-- V19: Remediation of Cross-Module Foreign Keys, Audit Lock Pre-Seeding,
-- and Inbox ID Expansion to 255 Chars (Enterprise Production Readiness)
-- Compatible with PostgreSQL 16 and H2 (PostgreSQL Mode)
-- ===================================================================

-- 1. Pre-seed missing distributed lock for archiveOldAuditLogs (FIX MEDIUM-6)
INSERT INTO distributed_locks (lock_name, locked_until, locked_by)
SELECT 'archiveOldAuditLogs', TIMESTAMP '1970-01-01 00:00:00', 'init'
WHERE NOT EXISTS (SELECT 1 FROM distributed_locks WHERE lock_name = 'archiveOldAuditLogs');

-- 2. Decouple Bounded Contexts: Remove cross-module DB Foreign Key (FIX MEDIUM-8)
-- DDD Principle: Bounded Contexts Comenzi and Calitate are independent aggregates.
-- Aggregates must reference each other across contexts via Value Object identities (IdFurnizor),
-- not through physical relational database foreign keys.
-- Referential integrity is preserved and validated at the Application Service layer.
ALTER TABLE comenzi_aprovizionare DROP CONSTRAINT IF EXISTS fk_comenzi_furnizor;

-- 3. Expand shared_inbox primary key capacity to 255 characters (FIX LOW-3)
-- Accommodates longer consumer identifiers (e.g. package.Class) + event UUID without truncation risk.
ALTER TABLE shared_inbox ALTER COLUMN id TYPE VARCHAR(255);
