-- Private PostgreSQL database only. Never expose these tables via client APIs.
-- Apply as migration owner; grant the worker only its required table privileges.
BEGIN;
CREATE TABLE IF NOT EXISTS knowledge_publication_job (
  id uuid PRIMARY KEY,
  digest text NOT NULL CHECK (digest ~ '^[0-9a-f]{64}$'),
  kind text NOT NULL CHECK (kind IN ('community','documentary')),
  reviewed_change jsonb NOT NULL,
  -- References private admission/participation record; never part of corpus.
  admission_ref text NOT NULL,
  state text NOT NULL DEFAULT 'queued' CHECK (state IN ('queued','published','review_required','cancelled')),
  created_at timestamptz NOT NULL DEFAULT now(),
  completed_at timestamptz,
  result_sequence bigint,
  result_head text CHECK (result_head IS NULL OR result_head ~ '^[0-9a-f]{40}$'),
  CHECK (octet_length(reviewed_change::text) <= 1048576)
);
CREATE INDEX IF NOT EXISTS knowledge_publication_pending ON knowledge_publication_job(created_at,id) WHERE state='queued';
REVOKE ALL ON knowledge_publication_job FROM PUBLIC;
COMMIT;
