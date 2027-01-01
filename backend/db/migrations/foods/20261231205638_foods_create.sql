CREATE TABLE foods (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    restaurant_id UUID NOT NULL REFERENCES restaurants (id),
    name TEXT NOT NULL CHECK (btrim(name) <> ''),
    price_toman BIGINT NOT NULL CHECK (price_toman BETWEEN 0 AND 9007199254740991),
    is_available BOOLEAN NOT NULL DEFAULT true
);

CREATE INDEX foods_restaurant_id_idx ON foods (restaurant_id);
