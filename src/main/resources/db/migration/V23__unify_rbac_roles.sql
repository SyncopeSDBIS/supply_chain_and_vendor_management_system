-- ============================================================================
-- V23: Unify legacy RBAC roles into 5 canonical enterprise roles
-- Canonical roles:
--   ROLE_ADMIN
--   ROLE_PROCUREMENT
--   ROLE_FINANCE
--   ROLE_QUALITY
--   ROLE_WAREHOUSE
--
-- Idempotent migration: safe to re-run; preserves all users and accounts.
--
-- Rollback Strategy (manual, if ever required):
--   Because multiple legacy aliases collapse into each canonical role,
--   exact 1:1 rollback requires restoring from a pre-migration snapshot of
--   securitate_utilizatori(id, rol), e.g.:
--     CREATE TABLE securitate_utilizatori_rol_backup AS SELECT id, rol FROM securitate_utilizatori;
--   and restoring via:
--     UPDATE securitate_utilizatori u
--     SET rol = b.rol
--     FROM securitate_utilizatori_rol_backup b
--     WHERE u.id = b.id;
-- ============================================================================

-- 1. Admin / Executive / Auditor -> ROLE_ADMIN
UPDATE securitate_utilizatori
SET rol = 'ROLE_ADMIN'
WHERE UPPER(TRIM(rol)) IN (
    'ADMIN', 'ROLE_ADMIN',
    'ADMINISTRATOR', 'ROLE_ADMINISTRATOR',
    'CEO', 'ROLE_CEO',
    'DIRECTOR', 'ROLE_DIRECTOR',
    'DIRECTOR_GENERAL', 'ROLE_DIRECTOR_GENERAL',
    'MANAGER_GENERAL', 'ROLE_MANAGER_GENERAL',
    'AUDITOR', 'ROLE_AUDITOR'
);

-- 2. Procurement / Buyer / Supplier -> ROLE_PROCUREMENT
UPDATE securitate_utilizatori
SET rol = 'ROLE_PROCUREMENT'
WHERE UPPER(TRIM(rol)) IN (
    'PROCUREMENT', 'ROLE_PROCUREMENT',
    'BUYER', 'ROLE_BUYER',
    'RESPONSABIL_ACHIZITII', 'ROLE_RESPONSABIL_ACHIZITII',
    'REFERENT_APROVIZIONARE', 'ROLE_REFERENT_APROVIZIONARE',
    'MANAGER_ACHIZITII', 'ROLE_MANAGER_ACHIZITII',
    'MANAGER_APROVIZIONARE', 'ROLE_MANAGER_APROVIZIONARE',
    'DIRECTOR_ACHIZITII', 'ROLE_DIRECTOR_ACHIZITII',
    'MANAGER_DEPARTAMENT', 'ROLE_MANAGER_DEPARTAMENT',
    'SUPPLIER', 'ROLE_SUPPLIER',
    'FURNIZOR', 'ROLE_FURNIZOR'
);

-- 3. Finance / Accounting / Treasury / CFO -> ROLE_FINANCE
UPDATE securitate_utilizatori
SET rol = 'ROLE_FINANCE'
WHERE UPPER(TRIM(rol)) IN (
    'FINANCE', 'ROLE_FINANCE',
    'ACCOUNTANT', 'ROLE_ACCOUNTANT',
    'CONTABIL', 'ROLE_CONTABIL',
    'CONTABIL_SEF', 'ROLE_CONTABIL_SEF',
    'TREZORIER', 'ROLE_TREZORIER',
    'OFITER_FINANCIAR', 'ROLE_OFITER_FINANCIAR',
    'DIRECTOR_FINANCIAR', 'ROLE_DIRECTOR_FINANCIAR',
    'DIRECTOR_ECONOMIC', 'ROLE_DIRECTOR_ECONOMIC',
    'CFO', 'ROLE_CFO'
);

-- 4. Quality Assurance / Inspections / NCR -> ROLE_QUALITY
UPDATE securitate_utilizatori
SET rol = 'ROLE_QUALITY'
WHERE UPPER(TRIM(rol)) IN (
    'QUALITY', 'ROLE_QUALITY',
    'QUALITY_INSPECTOR', 'ROLE_QUALITY_INSPECTOR',
    'QUALITY_MANAGER', 'ROLE_QUALITY_MANAGER',
    'INSPECTOR', 'ROLE_INSPECTOR',
    'INSPECTOR_CALITATE', 'ROLE_INSPECTOR_CALITATE',
    'SEF_CALITATE', 'ROLE_SEF_CALITATE',
    'MANAGER_CALITATE', 'ROLE_MANAGER_CALITATE',
    'DIRECTOR_CALITATE', 'ROLE_DIRECTOR_CALITATE'
);

-- 5. Warehouse / Receiving / Logistics -> ROLE_WAREHOUSE
UPDATE securitate_utilizatori
SET rol = 'ROLE_WAREHOUSE'
WHERE UPPER(TRIM(rol)) IN (
    'WAREHOUSE', 'ROLE_WAREHOUSE',
    'WAREHOUSE_KEEPER', 'ROLE_WAREHOUSE_KEEPER',
    'OPERATOR_RECEPTIE', 'ROLE_OPERATOR_RECEPTIE',
    'GESTIONAR', 'ROLE_GESTIONAR'
);
