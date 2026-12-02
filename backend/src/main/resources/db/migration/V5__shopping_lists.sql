-- Shopping lists (MMF 4). A list belongs to one household. Lines are a copy of recipe
-- ingredients (source 'plan') or items the household added by hand (source 'extra').
-- Quantities are exact decimals, same as pantry items. conversion_issue is set when a
-- pantry unit cannot be converted; null means the line is usable as stored.
-- submission_id records a purchase apply so a repeated submit can be recognized later.

create table shopping_lists (
    id             uuid primary key,
    household_id   uuid         not null references households (id) on delete cascade,
    submission_id  varchar(80),
    created_at     timestamptz  not null,
    updated_at     timestamptz  not null
);
create index shopping_lists_household_idx on shopping_lists (household_id, created_at);
create unique index shopping_lists_submission_idx
    on shopping_lists (household_id, submission_id) where submission_id is not null;

create table shopping_lines (
    id                uuid primary key,
    list_id           uuid           not null references shopping_lists (id) on delete cascade,
    name              varchar(100)   not null,
    quantity          numeric(18, 6) not null check (quantity > 0),
    unit              varchar(30)    not null,
    source            varchar(10)    not null check (source in ('plan', 'extra')),
    conversion_issue  varchar(200),
    position          integer        not null check (position >= 0)
);
create index shopping_lines_list_idx on shopping_lines (list_id, position);
