-- PA#5: append-only history of appeal decisions, and the evidence/note a TA confirms for a verdict.

-- 1. Every accept/reject of an appeal keeps who, when, why and the mark before/after (FAQ-12, FAQ-14).
CREATE TABLE IF NOT EXISTS appeal_decisions (
    id                  BIGSERIAL   PRIMARY KEY,
    appeal_id           BIGINT      NOT NULL REFERENCES appeals(id) ON DELETE CASCADE,
    status              VARCHAR(16) NOT NULL CHECK (status IN ('accepted', 'rejected')),
    reason              TEXT        NOT NULL,
    decided_by          UUID        NOT NULL REFERENCES users(id),
    decided_at          TIMESTAMPTZ NOT NULL,
    score_before_tenths INT         NULL CHECK (score_before_tenths BETWEEN 0 AND 100),
    score_after_tenths  INT         NULL CHECK (score_after_tenths BETWEEN 0 AND 100)
);

CREATE INDEX IF NOT EXISTS idx_appeal_decisions_appeal_id ON appeal_decisions(appeal_id);

-- Keep the latest decision of appeals decided before this table existed. Marks before/after were not
-- recorded at the time, so they stay NULL.
INSERT INTO appeal_decisions (appeal_id, status, reason, decided_by, decided_at)
SELECT a.id, a.status, a.decision_reason, a.decided_by, a.decided_at
FROM appeals a
WHERE a.status IN ('accepted', 'rejected')
  AND a.decision_reason IS NOT NULL
  AND a.decided_by IS NOT NULL
  AND a.decided_at IS NOT NULL;

-- 2. Code lines and note confirmed by the TA (FAQ-08, FAQ-09). The checker's own evidence is kept.
ALTER TABLE review_items ADD COLUMN IF NOT EXISTS decision_evidence_json TEXT NULL;
ALTER TABLE review_items ADD COLUMN IF NOT EXISTS decision_note TEXT NULL;
