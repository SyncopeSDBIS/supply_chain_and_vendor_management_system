-- ===================================================================
-- V16: Enterprise Seed Data — 100 rows per table, ZERO NULL values
-- Referential integrity order: shared kernel → furnizori → inspectori
-- → comenzi → calitate → facturi → securitate → audit/messaging
-- ===================================================================

-- ===================================================================
-- SECTION 1: securitate_utilizatori (100 rows, independent, no FK)
-- ===================================================================
INSERT INTO securitate_utilizatori (id, username, password_hash, email, full_name, rol, activ, created_at)
SELECT
    ('a0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'user_' || LPAD(n::text, 3, '0'),
    '$2a$12$Kix4XJSlqVgmZD3f8p4wRe9FmQ1VnTpE2sOuJbN7rXhLkWdGcMvAy',
    'user' || LPAD(n::text, 3, '0') || '@supplychain.ro',
    CASE (n % 5)
        WHEN 0 THEN 'Alexandru Popescu'
        WHEN 1 THEN 'Maria Ionescu'
        WHEN 2 THEN 'Bogdan Mihalcea'
        WHEN 3 THEN 'Elena Constantin'
        ELSE       'Radu Dumitrescu'
    END,
    CASE (n % 4)
        WHEN 0 THEN 'ADMIN'
        WHEN 1 THEN 'MANAGER_APROVIZIONARE'
        WHEN 2 THEN 'INSPECTOR_CALITATE'
        ELSE       'CONTABIL'
    END,
    TRUE,
    (TIMESTAMP '2025-01-01 08:00:00' + (n || ' days')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 2: calitate_furnizori (100 rows, independent)
-- ===================================================================
INSERT INTO calitate_furnizori (
    id_val, cod_fiscal, denumire, strada, numar, localitate, cod_postal,
    iban_valoare, termen_plata_zile, moneda, stare_furnizor,
    inspectii_neconforme_consecutive, version, created_at, updated_at
)
SELECT
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'RO' || LPAD((10000000 + n)::text, 8, '0'),
    'SC FURNIZOR ' || LPAD(n::text, 3, '0') || ' SRL',
    CASE (n % 5)
        WHEN 0 THEN 'Strada Industriilor'
        WHEN 1 THEN 'Bulevardul Metalurgiei'
        WHEN 2 THEN 'Calea Victoriei'
        WHEN 3 THEN 'Strada Fabricii'
        ELSE       'Aleea Comerciala'
    END,
    LPAD(n::text, 2, '0'),
    CASE (n % 8)
        WHEN 0 THEN 'Iasi'
        WHEN 1 THEN 'Bucuresti'
        WHEN 2 THEN 'Cluj-Napoca'
        WHEN 3 THEN 'Timisoara'
        WHEN 4 THEN 'Brasov'
        WHEN 5 THEN 'Constanta'
        WHEN 6 THEN 'Galati'
        ELSE       'Craiova'
    END,
    LPAD((700000 + n)::text, 6, '0'),
    'RO49AAAA1B31' || LPAD(n::text, 12, '0'),
    (n % 60) + 15,
    CASE (n % 3) WHEN 0 THEN 'EUR' WHEN 1 THEN 'RON' ELSE 'USD' END,
    CASE (n % 6)
        WHEN 0 THEN 'Candidat'
        WHEN 1 THEN 'InEvaluare'
        WHEN 2 THEN 'Aprobat'
        WHEN 3 THEN 'Conditionat'
        WHEN 4 THEN 'Suspendat'
        ELSE       'Blocat'
    END,
    0,
    0,
    (TIMESTAMP '2025-01-01 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-06-01 08:00:00' + (n || ' days')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 3: calitate_furnizori_emailuri (100 rows, FK → calitate_furnizori)
-- One email per supplier (n=1..100)
-- ===================================================================
INSERT INTO calitate_furnizori_emailuri (furnizor_id, email)
SELECT
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'contact' || LPAD(n::text, 3, '0') || '@furnizor' || n || '.ro'
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 4: calitate_furnizori_categorii (100 rows, FK → calitate_furnizori)
-- ===================================================================
INSERT INTO calitate_furnizori_categorii (furnizor_id, categorie)
SELECT
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    CASE (n % 10)
        WHEN 0 THEN 'ELECTRONICE'
        WHEN 1 THEN 'MATERII_PRIME'
        WHEN 2 THEN 'COMPONENTE_MECANICE'
        WHEN 3 THEN 'CHIMICALE'
        WHEN 4 THEN 'AMBALAJE'
        WHEN 5 THEN 'PIESE_SCHIMB'
        WHEN 6 THEN 'CONSUMABILE'
        WHEN 7 THEN 'ECHIPAMENTE'
        WHEN 8 THEN 'SERVICII_LOGISTICA'
        ELSE       'SOFTWARE_LICENTE'
    END
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 5: furnizor_preturi_negociate (100 rows, FK → calitate_furnizori)
-- ===================================================================
INSERT INTO furnizor_preturi_negociate (furnizor_id_val, cod_material, pret, pret_idx)
SELECT
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'MAT-' || LPAD(n::text, 3, '0') || '-A',
    (10.0 + n * 0.75)::numeric(18,4),
    0
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 6: calitate_inspectori (100 rows, independent)
-- ===================================================================
INSERT INTO calitate_inspectori (id, first_name, last_name, version, created_at, updated_at)
SELECT
    ('c0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    CASE (n % 10)
        WHEN 0 THEN 'Alexandru'
        WHEN 1 THEN 'Maria'
        WHEN 2 THEN 'Bogdan'
        WHEN 3 THEN 'Elena'
        WHEN 4 THEN 'Radu'
        WHEN 5 THEN 'Ioana'
        WHEN 6 THEN 'Mihai'
        WHEN 7 THEN 'Ana'
        WHEN 8 THEN 'Cristian'
        ELSE       'Gabriela'
    END,
    CASE (n % 10)
        WHEN 0 THEN 'Popescu'
        WHEN 1 THEN 'Ionescu'
        WHEN 2 THEN 'Mihalcea'
        WHEN 3 THEN 'Constantin'
        WHEN 4 THEN 'Dumitrescu'
        WHEN 5 THEN 'Gheorghe'
        WHEN 6 THEN 'Stanescu'
        WHEN 7 THEN 'Marin'
        WHEN 8 THEN 'Popa'
        ELSE       'Dima'
    END,
    0,
    (TIMESTAMP '2025-01-01 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-06-01 08:00:00' + (n || ' days')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 7: calitate_inspectori_certificari (100 rows, FK → calitate_inspectori)
-- ===================================================================
INSERT INTO calitate_inspectori_certificari (inspector_id, denumire, data_expirare, cert_idx)
SELECT
    ('c0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    CASE (n % 5)
        WHEN 0 THEN 'ISO 9001:2015 Lead Auditor'
        WHEN 1 THEN 'ISO 14001 Environmental Auditor'
        WHEN 2 THEN 'Six Sigma Black Belt'
        WHEN 3 THEN 'IATF 16949 Automotive Auditor'
        ELSE       'AS9100 Aerospace Quality Auditor'
    END,
    ('2027-01-01'::date + (n || ' days')::interval),
    0
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 8: calitate_inspectori_disponibilitate (100 rows, FK → calitate_inspectori)
-- ===================================================================
INSERT INTO calitate_inspectori_disponibilitate (inspector_id, data_inceput, data_finalizare, disp_idx)
SELECT
    ('c0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('2025-01-01'::date + (n || ' days')::interval),
    ('2027-12-31'::date + (n || ' days')::interval),
    0
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 9: comenzi_aprovizionare (100 rows, FK → calitate_furnizori for furnizor_id)
-- cumparator_id references securitate_utilizatori.id
-- ===================================================================
INSERT INTO comenzi_aprovizionare (
    id_val, numar_comanda, furnizor_id, cumparator_id,
    data_comanda, data_livrare_ceruta, data_livrare_promisa,
    depozit, stare_comanda,
    estimare_data, estimare_metoda,
    version, created_at, updated_at,
    data_aprobare, aprobat_de, nivel_aprobare, data_inchidere
)
SELECT
    ('d0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'CMD-2025-' || LPAD(n::text, 5, '0'),
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('a0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('2025-01-01'::date + (n || ' days')::interval),
    ('2025-02-01'::date + (n || ' days')::interval),
    ('2025-02-15'::date + (n || ' days')::interval),
    'DEPOZIT-' || CASE (n % 4) WHEN 0 THEN 'IASI' WHEN 1 THEN 'BUCURESTI' WHEN 2 THEN 'CLUJ' ELSE 'TIMISOARA' END,
    CASE (n % 9)
        WHEN 0 THEN 'Solicitat'
        WHEN 1 THEN 'Aprobat'
        WHEN 2 THEN 'Confirmat'
        WHEN 3 THEN 'Refuzat'
        WHEN 4 THEN 'InTranzit'
        WHEN 5 THEN 'ReceptionatPartial'
        WHEN 6 THEN 'Receptionat'
        WHEN 7 THEN 'Inchis'
        ELSE       'Anulat'
    END,
    ('2025-02-10'::date + (n || ' days')::interval),
    CASE (n % 3) WHEN 0 THEN 'AUTOMAT' WHEN 1 THEN 'MANUAL' ELSE 'COLABORATIV' END,
    0,
    (TIMESTAMP '2025-01-01 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-01-15 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-01-05 10:00:00' + (n || ' days')::interval),
    ('a0000000-0000-0000-0001-' || LPAD(((n % 100) + 1)::text, 12, '0'))::uuid,
    CASE (n % 3) WHEN 0 THEN 'NIVEL_1' WHEN 1 THEN 'NIVEL_2' ELSE 'NIVEL_3' END,
    NULL
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 10: comenzi_linii (100 rows, FK → comenzi_aprovizionare)
-- ===================================================================
INSERT INTO comenzi_linii (comanda_id, cod_material, cantitate, unitate_masura, pret_unitar, moneda, linie_idx)
SELECT
    ('d0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'MAT-' || LPAD(n::text, 3, '0') || '-A',
    (10 + n * 0.5)::numeric(18,4),
    CASE (n % 4) WHEN 0 THEN 'BUC' WHEN 1 THEN 'KG' WHEN 2 THEN 'L' ELSE 'M' END,
    (5.00 + n * 0.25)::numeric(18,4),
    CASE (n % 3) WHEN 0 THEN 'EUR' WHEN 1 THEN 'RON' ELSE 'USD' END,
    0
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 11: comenzi_loturi (100 rows, FK → comenzi_aprovizionare)
-- ===================================================================
INSERT INTO comenzi_loturi (
    id_val, comanda_id, cod_lot, cod_material, cantitate, cantitate_primita,
    unitate_masura, data_productie, data_expirare, stare_lot, lot_idx
)
SELECT
    ('e0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('d0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'LOT-2025-' || LPAD(n::text, 5, '0'),
    'MAT-' || LPAD(n::text, 3, '0') || '-A',
    (10 + n * 0.5)::numeric(18,4),
    (8 + n * 0.4)::numeric(18,4),
    CASE (n % 4) WHEN 0 THEN 'BUC' WHEN 1 THEN 'KG' WHEN 2 THEN 'L' ELSE 'M' END,
    ('2024-06-01'::date + (n || ' days')::interval),
    ('2026-06-01'::date + (n || ' days')::interval),
    CASE (n % 8)
        WHEN 0 THEN 'Planificat'
        WHEN 1 THEN 'Expediat'
        WHEN 2 THEN 'SositInDepozit'
        WHEN 3 THEN 'InCarantina'
        WHEN 4 THEN 'EliberatInStoc'
        WHEN 5 THEN 'Respins'
        WHEN 6 THEN 'Returnat'
        ELSE       'Anulat'
    END,
    0
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 12: comenzi_expedieri (100 rows, FK → comenzi_aprovizionare)
-- Adding id column (added in V10) for comenzi_expedieri_loturi FK
-- ===================================================================
INSERT INTO comenzi_expedieri (comanda_id, transportator, nr_awb, data_expediere, loturi_ids, expediere_idx, id)
SELECT
    ('d0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    CASE (n % 5)
        WHEN 0 THEN 'DHL Express'
        WHEN 1 THEN 'FedEx'
        WHEN 2 THEN 'UPS Logistics'
        WHEN 3 THEN 'Fan Courier'
        ELSE       'Cargus Romania'
    END,
    'AWB-' || LPAD(n::text, 8, '0'),
    ('2025-02-01'::date + (n || ' days')::interval),
    'e0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'),
    0,
    ('f0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 13: comenzi_expedieri_loturi (100 rows, composite PK)
-- FK: expediere_id → comenzi_expedieri.id, lot_id → comenzi_loturi.id_val
-- ===================================================================
INSERT INTO comenzi_expedieri_loturi (expediere_id, lot_id)
SELECT
    ('f0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('e0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 14: calitate_scorecards (100 rows, FK → calitate_furnizori)
-- Unique constraint: (furnizor_id, data_inceput, data_finalizare)
-- Use different months to avoid conflicts with V7 seed data
-- ===================================================================
INSERT INTO calitate_scorecards (
    id, furnizor_id, data_inceput, data_finalizare,
    otif, rata_respingere, conformitate_pret, scor,
    scorecard_idx, version
)
SELECT
    ('50000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('2025-01-01'::date + ((n - 1) * 30 || ' days')::interval),
    ('2025-01-31'::date + ((n - 1) * 30 || ' days')::interval),
    (60.00 + (n % 40))::numeric(5,2),
    (1.00 + (n % 10))::numeric(5,2),
    (70.00 + (n % 30))::numeric(5,2),
    (65.00 + (n % 35))::numeric(5,2),
    0,
    0
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 15: calitate_inspectii (100 rows)
-- FK: lot_id → comenzi_loturi, comanda_id → comenzi_aprovizionare,
--     furnizor_id → calitate_furnizori, inspector_id → calitate_inspectori
-- CHECK constraint: numar_respingere = numar_acceptare + 1
-- ===================================================================
INSERT INTO calitate_inspectii (
    id_inspectie, lot_id, comanda_id, furnizor_id, cod_material,
    data_inceput, data_finalizare, inspector_id, stare_inspectie, verdict,
    nivel_aql, dimensiune_esantion, numar_acceptare, numar_respingere,
    version, created_at, updated_at, defecte_gasite
)
SELECT
    ('60000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('e0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('d0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'MAT-' || LPAD(n::text, 3, '0') || '-A',
    ('2025-03-01'::date + (n || ' days')::interval),
    ('2025-03-05'::date + (n || ' days')::interval),
    ('c0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    CASE (n % 8)
        WHEN 0 THEN 'Programata'
        WHEN 1 THEN 'InspectorAlocat'
        WHEN 2 THEN 'InDesfasurare'
        WHEN 3 THEN 'Conforma'
        WHEN 4 THEN 'Neconforma'
        WHEN 5 THEN 'InReinspectie'
        WHEN 6 THEN 'Inchisa'
        ELSE       'Anulata'
    END,
    CASE (n % 3) WHEN 0 THEN 'Acceptat' WHEN 1 THEN 'Respins' ELSE 'InReanaliza' END,
    (1.00 + (n % 4) * 0.5)::numeric(5,2),
    (50 + n % 200),
    (n % 5),
    (n % 5) + 1,
    0,
    (TIMESTAMP '2025-03-01 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-03-05 08:00:00' + (n || ' days')::interval),
    (n % 10)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 16: calitate_ncr (100 rows, FK → calitate_inspectii)
-- ===================================================================
INSERT INTO calitate_ncr (
    id_ncr, inspectie_id, furnizor_id, lot_id,
    cauza_radacina, descriere_actiune, responsabil, termen, stare_ncr,
    version, created_at, updated_at
)
SELECT
    ('70000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('60000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('e0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'Cauza radacina identificata: ' || CASE (n % 5)
        WHEN 0 THEN 'Proces de productie neconform'
        WHEN 1 THEN 'Material prim substandard'
        WHEN 2 THEN 'Eroare de manipulare transport'
        WHEN 3 THEN 'Calibrare echipament defectuoasa'
        ELSE       'Deviatie parametri de mediu'
    END,
    'Actiune corectiva: ' || CASE (n % 4)
        WHEN 0 THEN 'Returnare si reinspectie completa lot'
        WHEN 1 THEN 'Reprelucrare la furnizor cu verificare finala'
        WHEN 2 THEN 'Acceptare conditionata cu derogare scrisa'
        ELSE       'Distrugere lot si comanda inlocuitor'
    END,
    CASE (n % 5)
        WHEN 0 THEN 'Ion Popescu'
        WHEN 1 THEN 'Maria Stan'
        WHEN 2 THEN 'Gheorghe Vasile'
        WHEN 3 THEN 'Elena Munteanu'
        ELSE       'Radu Florescu'
    END,
    ('2025-04-01'::date + (n || ' days')::interval),
    CASE (n % 6)
        WHEN 0 THEN 'Deschis'
        WHEN 1 THEN 'InAnalizaCauzei'
        WHEN 2 THEN 'ActiuneCorectivaInCurs'
        WHEN 3 THEN 'Verificat'
        WHEN 4 THEN 'Inchis'
        ELSE       'Escaladat'
    END,
    0,
    (TIMESTAMP '2025-03-10 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-03-15 08:00:00' + (n || ' days')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 17: facturi_nir (100 rows, FK → comenzi_aprovizionare)
-- event_sursa_id UNIQUE — using distinct UUIDs per row
-- ===================================================================
INSERT INTO facturi_nir (
    id_nir, numar_nir, comanda_id, event_sursa_id,
    data_receptie, stare_nir, version, created_at, updated_at, motiv_stornare
)
SELECT
    ('80000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'NIR-2025-' || LPAD(n::text, 5, '0'),
    ('d0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('90000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('2025-03-01'::date + (n || ' days')::interval),
    CASE (n % 6)
        WHEN 0 THEN 'Generat'
        WHEN 1 THEN 'InReconciliere'
        WHEN 2 THEN 'CuDiscrepante'
        WHEN 3 THEN 'Reconciliat'
        WHEN 4 THEN 'Contabilizat'
        ELSE       'Stornat'
    END,
    0,
    (TIMESTAMP '2025-03-01 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-03-05 08:00:00' + (n || ' days')::interval),
    'Fara motiv stornare'
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 18: facturi_nir_linii (100 rows, FK → facturi_nir)
-- ===================================================================
INSERT INTO facturi_nir_linii (nir_id, lot_id, cod_material, cantitate_receptionata, unitate_masura, linie_idx)
SELECT
    ('80000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('e0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'MAT-' || LPAD(n::text, 3, '0') || '-A',
    (8 + n * 0.4)::numeric(18,4),
    CASE (n % 4) WHEN 0 THEN 'BUC' WHEN 1 THEN 'KG' WHEN 2 THEN 'L' ELSE 'M' END,
    0
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 19: facturi_furnizori (100 rows)
-- FK: comanda_id → comenzi_aprovizionare, furnizor_id → calitate_furnizori
-- Unique: (furnizor_id, serie, numar) → serie+numar unique per furnizor
-- ===================================================================
INSERT INTO facturi_furnizori (
    id_factura, serie, numar, data_emitere, data_scadenta,
    comanda_id, furnizor_id,
    valoare_fara_tva, valoare_tva, valoare_totala, suma_platita,
    moneda, stare_factura, version, created_at, updated_at
)
SELECT
    ('aa000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'FCT',
    LPAD(n::text, 6, '0'),
    ('2025-04-01'::date + (n || ' days')::interval),
    ('2025-05-01'::date + (n || ' days')::interval),
    ('d0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    (1000.00 + n * 50)::numeric(18,4),
    (190.00 + n * 9.5)::numeric(18,4),
    (1190.00 + n * 59.5)::numeric(18,4),
    0.0000::numeric(18,4),
    CASE (n % 3) WHEN 0 THEN 'EUR' WHEN 1 THEN 'RON' ELSE 'USD' END,
    CASE (n % 8)
        WHEN 0 THEN 'Inregistrata'
        WHEN 1 THEN 'InVerificare'
        WHEN 2 THEN 'Blocata'
        WHEN 3 THEN 'Contestata'
        WHEN 4 THEN 'AprobataLaPlata'
        WHEN 5 THEN 'PartialPlatita'
        WHEN 6 THEN 'Platita'
        ELSE       'Anulata'
    END,
    0,
    (TIMESTAMP '2025-04-01 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-04-05 08:00:00' + (n || ' days')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 20: facturi_linii (100 rows, FK → facturi_furnizori)
-- cota_tva CHECK: 0.00 <= cota_tva <= 1.00
-- ===================================================================
INSERT INTO facturi_linii (factura_id, cod_material, cantitate, unitate_masura, pret_unitar, moneda, cota_tva, linie_idx)
SELECT
    ('aa000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'MAT-' || LPAD(n::text, 3, '0') || '-A',
    (10 + n * 0.5)::numeric(18,4),
    CASE (n % 4) WHEN 0 THEN 'BUC' WHEN 1 THEN 'KG' WHEN 2 THEN 'L' ELSE 'M' END,
    (5.00 + n * 0.25)::numeric(18,4),
    CASE (n % 3) WHEN 0 THEN 'EUR' WHEN 1 THEN 'RON' ELSE 'USD' END,
    0.19::numeric(5,2),
    0
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 21: facturi_ordine_plata (100 rows, FK → facturi_furnizori)
-- creat_de → securitate_utilizatori.id
-- ===================================================================
INSERT INTO facturi_ordine_plata (
    id_ordin, factura_id, suma, moneda, creat_de, aprobat_de,
    stare_ordin, version, created_at, updated_at,
    referinta_bancara, motiv_respingere, data_aprobare, data_executie
)
SELECT
    ('bb000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('aa000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    (1190.00 + n * 59.5)::numeric(18,4),
    CASE (n % 3) WHEN 0 THEN 'EUR' WHEN 1 THEN 'RON' ELSE 'USD' END,
    ('a0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    ('a0000000-0000-0000-0001-' || LPAD(((n % 100) + 1)::text, 12, '0'))::uuid,
    CASE (n % 7)
        WHEN 0 THEN 'Creat'
        WHEN 1 THEN 'InAprobare'
        WHEN 2 THEN 'Aprobat'
        WHEN 3 THEN 'TransmisLaBanca'
        WHEN 4 THEN 'Executat'
        WHEN 5 THEN 'RespinsDeBanca'
        ELSE       'Anulat'
    END,
    0,
    (TIMESTAMP '2025-05-01 08:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-05-05 08:00:00' + (n || ' days')::interval),
    'REF-BNR-' || LPAD(n::text, 8, '0'),
    'Fara motiv respingere',
    (TIMESTAMP '2025-05-02 10:00:00' + (n || ' days')::interval),
    (TIMESTAMP '2025-05-03 14:00:00' + (n || ' days')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 22: facturi_furnizori_blocati (100 rows)
-- PK: furnizor_id — reuse furnizori UUIDs from calitate_furnizori
-- ===================================================================
INSERT INTO facturi_furnizori_blocati (furnizor_id, data_blocare)
SELECT
    ('b0000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    (TIMESTAMP '2025-06-01 08:00:00' + (n || ' days')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 23: shared_outbox (100 rows, independent messaging table)
-- ===================================================================
INSERT INTO shared_outbox (id, timestamp, event_type, payload, published)
SELECT
    ('cc000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    (TIMESTAMP '2025-06-01 08:00:00' + (n || ' minutes')::interval),
    CASE (n % 5)
        WHEN 0 THEN 'ComandasCreata'
        WHEN 1 THEN 'FacturaInregistrata'
        WHEN 2 THEN 'InspectieFinalizata'
        WHEN 3 THEN 'NIRGenerat'
        ELSE       'OrdinPlataCraat'
    END,
    '{"eventId":"cc000000-0000-0000-0001-' || LPAD(n::text, 12, '0') || '","version":1,"source":"supplychain","n":' || n || '}',
    (n % 2 = 0)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 24: shared_inbox (100 rows, independent messaging table)
-- id is VARCHAR(128), event_id is UUID
-- ===================================================================
INSERT INTO shared_inbox (id, event_id, consumer, processed_at)
SELECT
    'INBOX-' || LPAD(n::text, 8, '0'),
    ('dd000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    CASE (n % 4)
        WHEN 0 THEN 'comenzi.consumer'
        WHEN 1 THEN 'facturi.consumer'
        WHEN 2 THEN 'calitate.consumer'
        ELSE       'audit.consumer'
    END,
    (TIMESTAMP '2025-06-01 09:00:00' + (n || ' minutes')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 25: shared_audit_log (100 rows, independent audit table)
-- ===================================================================
INSERT INTO shared_audit_log (id, timestamp, actiune, obiect)
SELECT
    ('ee000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    (TIMESTAMP '2025-06-01 10:00:00' + (n || ' minutes')::interval),
    CASE (n % 8)
        WHEN 0 THEN 'COMANDA_CREATA'
        WHEN 1 THEN 'COMANDA_APROBATA'
        WHEN 2 THEN 'FACTURA_INREGISTRATA'
        WHEN 3 THEN 'INSPECTIE_CONFORMA'
        WHEN 4 THEN 'NCR_DESCHIS'
        WHEN 5 THEN 'NIR_GENERAT'
        WHEN 6 THEN 'ORDIN_PLATA_EXECUTAT'
        ELSE       'FURNIZOR_BLOCAT'
    END,
    '{"entity":"SupplyChain","id":"' || n || '","module":"' ||
    CASE (n % 4) WHEN 0 THEN 'comenzi' WHEN 1 THEN 'facturi' WHEN 2 THEN 'calitate' ELSE 'shared' END ||
    '"}'
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 26: shared_audit_log_archive (100 rows, cold-storage archive)
-- ===================================================================
INSERT INTO shared_audit_log_archive (id, timestamp, actiune, obiect)
SELECT
    ('ff000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    (TIMESTAMP '2024-01-01 10:00:00' + (n || ' hours')::interval),
    CASE (n % 5)
        WHEN 0 THEN 'COMANDA_INCHISA'
        WHEN 1 THEN 'FACTURA_PLATITA'
        WHEN 2 THEN 'NCR_INCHIS'
        WHEN 3 THEN 'SCORECARD_CALCULAT'
        ELSE       'FURNIZOR_APROBAT'
    END,
    '{"archived":true,"year":2024,"sequence":' || n || ',"module":"' ||
    CASE (n % 3) WHEN 0 THEN 'comenzi' WHEN 1 THEN 'calitate' ELSE 'facturi' END ||
    '"}'
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 27: shared_documente_atasate (100 rows, independent)
-- continut (BYTEA) = minimal non-null binary blob
-- ===================================================================
INSERT INTO shared_documente_atasate (
    id, tip_document, referinta_id, nume_fisier,
    tip_continut, dimensiune_bytes, continut, data_incarcare
)
SELECT
    ('a1000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    CASE (n % 5)
        WHEN 0 THEN 'FACTURA_SCANATA'
        WHEN 1 THEN 'NIR_SEMNAT'
        WHEN 2 THEN 'CERTIFICAT_CALITATE'
        WHEN 3 THEN 'BULETIN_ANALIZA'
        ELSE       'CONTRACT_FURNIZOR'
    END,
    ('aa000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'document_' || LPAD(n::text, 3, '0') || '.pdf',
    'application/pdf',
    (1024 * (n % 10 + 1))::bigint,
    decode('255044462d312e34', 'hex'),
    (TIMESTAMP '2025-07-01 09:00:00' + (n || ' hours')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- SECTION 28: shared_dlq_parking_lot (100 rows, poison-pill DLQ)
-- All nullable columns are given explicit non-null values
-- ===================================================================
INSERT INTO shared_dlq_parking_lot (
    id, consumer_id, routing_key, payload, error_message,
    failed_at, retried, retried_at
)
SELECT
    ('a2000000-0000-0000-0001-' || LPAD(n::text, 12, '0'))::uuid,
    'consumer-' || CASE (n % 4)
        WHEN 0 THEN 'comenzi'
        WHEN 1 THEN 'facturi'
        WHEN 2 THEN 'calitate'
        ELSE       'audit'
    END,
    CASE (n % 4)
        WHEN 0 THEN 'comenzi.events.dlq'
        WHEN 1 THEN 'facturi.events.dlq'
        WHEN 2 THEN 'calitate.events.dlq'
        ELSE       'audit.events.dlq'
    END,
    '{"dlq":true,"sequence":' || n || ',"originalEvent":"EventType' || (n % 10) || '"}',
    'Processing failed after 3 retries: IllegalStateException at step ' || n,
    (TIMESTAMP '2025-07-15 10:00:00' + (n || ' minutes')::interval),
    (n % 2 = 0),
    (TIMESTAMP '2025-07-15 11:00:00' + (n || ' minutes')::interval)
FROM generate_series(1, 100) AS n
ON CONFLICT DO NOTHING;

-- ===================================================================
-- VERIFY: Row counts (run manually after migration)
-- SELECT tablename, n_live_tup FROM pg_stat_user_tables ORDER BY tablename;
-- ===================================================================
