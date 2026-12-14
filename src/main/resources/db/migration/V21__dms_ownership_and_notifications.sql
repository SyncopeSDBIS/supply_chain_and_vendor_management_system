-- V21: DMS document ownership column & persistent notification store (HIGH-05, HIGH-07)
ALTER TABLE shared_documente_atasate
    ADD COLUMN IF NOT EXISTS incarcat_de VARCHAR(150);

CREATE INDEX IF NOT EXISTS idx_documente_incarcat_de ON shared_documente_atasate(incarcat_de);

CREATE TABLE IF NOT EXISTS shared_notificari (
    id UUID PRIMARY KEY,
    tip_alerta VARCHAR(100) NOT NULL,
    entitate_id UUID,
    mesaj VARCHAR(1000) NOT NULL,
    nivel_severitate VARCHAR(30) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_notificari_entitate ON shared_notificari(entitate_id);
CREATE INDEX IF NOT EXISTS idx_notificari_created ON shared_notificari(created_at DESC);
