-- Discarded food (MMF 2 and 5). One row per discard, only ever inserted, so waste
-- analytics are always calculated from the same immutable facts. The item's name, unit,
-- and category are copied in, and item_id has no foreign key, so the record survives
-- later edits to the item or its removal. cost is the optional estimated value in
-- dollars; null means "not recorded", which is different from $0.
create table discard_events (
    id            uuid primary key,
    household_id  uuid           not null references households (id) on delete cascade,
    actor_user_id uuid           references users (id) on delete set null,
    item_id       uuid           not null,
    item_name     varchar(100)   not null,
    quantity      numeric(18, 6) not null check (quantity > 0),
    unit          varchar(30)    not null,
    category      varchar(50)    not null default '',
    reason        varchar(20)    not null check (reason in ('EXPIRED', 'SPOILED', 'LEFTOVERS', 'OTHER')),
    cost          numeric(10, 2) check (cost >= 0),
    created_at    timestamptz    not null
);
create index discard_events_household_time_idx on discard_events (household_id, created_at desc);
