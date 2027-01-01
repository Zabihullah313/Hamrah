CREATE TABLE restaurants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_user_id UUID NOT NULL UNIQUE,
    name TEXT NOT NULL CHECK (btrim(name) <> ''),
    is_open BOOLEAN NOT NULL DEFAULT false,
    menu_version BIGINT NOT NULL DEFAULT 0 CHECK (menu_version BETWEEN 0 AND 9007199254740991)
);

-- The shared users migration is not defined yet. Add its confirmed foreign key
-- in a follow-up migration after owner UUIDs can be checked against that schema.
