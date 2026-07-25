-- ============================================================
--  init-10-extensions.sql
--  PostgreSQL extensions (pgvector + pg_trgm)
--
--  MUST run first: ai_knowledge_chunk (vector type) + FTS depend on these
--  After reset schema public CASCADE, extensions are dropped and must be rebuilt
--  Requires superuser privilege (DBeaver/PostgreSQL default account works)
-- ============================================================

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

DO $$ BEGIN RAISE NOTICE 'init-10 extensions OK (vector + pg_trgm)'; END $$;