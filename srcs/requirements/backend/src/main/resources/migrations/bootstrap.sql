-- store applied schema versions and their execution dates
CREATE TABLE IF NOT EXISTS public.schema_migrations
(
	version		INTEGER PRIMARY KEY CHECK (version > 0),
	description	TEXT NOT NULL,
	applied_at	TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
