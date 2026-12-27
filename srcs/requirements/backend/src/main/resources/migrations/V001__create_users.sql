-- store registered player accounts and their authentication data
CREATE TABLE public.users
(
	id				BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
	username		VARCHAR(32) NOT NULL,
	email			VARCHAR(254) NOT NULL,
	password_hash	TEXT NOT NULL,
	created_at		TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
	updated_at		TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

	CONSTRAINT users_username_length CHECK (char_length(username) >= 3),
	CONSTRAINT users_email_length CHECK (char_length(email) > 0),
	CONSTRAINT users_password_hash_length CHECK (char_length(password_hash) > 0)
);

-- prevent duplicate usernames and emails regardless of letter case
CREATE UNIQUE INDEX users_username_unique ON public.users (lower(username));
CREATE UNIQUE INDEX users_email_unique ON public.users (lower(email));
