create table household_comments (
    id            uuid primary key,
    household_id  uuid         not null references households (id) on delete cascade,
    author_user_id uuid        not null references users (id) on delete cascade,
    resource_type varchar(20)  not null check (resource_type in ('MEAL_PLAN', 'SHOPPING_LIST')),
    resource_id   uuid         not null,
    body          varchar(1000) not null,
    created_at    timestamptz  not null,
    updated_at    timestamptz  not null
);
create index household_comments_resource_idx on household_comments (household_id, resource_type, resource_id, created_at);