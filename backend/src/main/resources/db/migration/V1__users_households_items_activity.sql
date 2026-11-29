-- Accounts, households, the shared inventory (MMF 1), and its activity history.

create table users (
    id            uuid primary key,
    email         varchar(254) not null unique,  -- stored lowercased
    display_name  varchar(50)  not null,
    password_hash varchar(100) not null,         -- bcrypt, never the password itself
    created_at    timestamptz  not null
);

create table households (
    id         uuid primary key,
    name       varchar(60) not null,
    created_at timestamptz not null
);

-- For now each user belongs to at most one household (user_id is unique).
create table household_members (
    id           uuid primary key,
    household_id uuid        not null references households (id) on delete cascade,
    user_id      uuid        not null unique references users (id) on delete cascade,
    role         varchar(10) not null check (role in ('OWNER', 'MEMBER')),
    joined_at    timestamptz not null,
    version      bigint      not null default 0
);

-- Every item belongs to one household; all queries filter on household_id.
-- version supports optimistic locking: a save based on an old version is rejected.
create table items (
    id           uuid primary key,
    household_id uuid          not null references households (id) on delete cascade,
    name         varchar(100)  not null,
    quantity     numeric(18, 6) not null check (quantity >= 0),
    unit         varchar(30)   not null,
    category     varchar(50)   not null default '',
    location     varchar(50)   not null,
    version      bigint        not null default 0,
    created_at   timestamptz   not null,
    updated_at   timestamptz   not null
);
create index items_household_idx on items (household_id, created_at);

-- Append-only history. item_id has no foreign key so entries survive item removal.
create table activity_events (
    id            uuid primary key,
    household_id  uuid         not null references households (id) on delete cascade,
    actor_user_id uuid         references users (id) on delete set null,
    item_id       uuid,
    action        varchar(20)  not null,
    message       varchar(300) not null,
    created_at    timestamptz  not null
);
create index activity_household_time_idx on activity_events (household_id, created_at desc);
