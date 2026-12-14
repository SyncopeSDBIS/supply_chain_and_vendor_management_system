-- ===================================================================
-- V22: Mark synthetic V16 seed rows in shared_outbox as published
-- Prevents legacy non-FQCN seed rows (dated 2025-06-01) from causing
-- false-positive OutboxHealthIndicator lag alerts and deserialization
-- warnings when the Transactional Outbox dispatcher is enabled.
-- ===================================================================
UPDATE shared_outbox
SET published = TRUE
WHERE published = FALSE
  AND id::text LIKE 'cc000000-0000-0000-0001-%';
