create table shopping_items (
    id            uuid primary key,
    household_id  uuid         not null references households (id) on delete cascade,
    name          varchar(200) not null,
    quantity      numeric(18, 6) not null check (quantity > 0),
    unit          varchar(30)  not null,
    assigned_user_id uuid       references users (id) on delete set null,
    purchased     boolean      not null default false,
    created_at    timestamptz   not null,
    updated_at    timestamptz   not null,
    version       bigint        not null default 0
);
create index shopping_items_household_idx on shopping_items (household_id, purchased, created_at);
create index shopping_items_assignee_idx on shopping_items (household_id, assigned_user_id);