-- AI meal plans (MMF 3). A valid proposal is saved as a DRAFT; a household member must
-- approve it explicitly before shopping-list reconciliation (MMF 4) can use it.
--
-- The request and plan are stored as JSON text: they are always read and written whole,
-- and their shape is defined by the Java records (docs/meal-plan-contract.md).
create table meal_plans (
    id           uuid primary key,
    household_id uuid        not null references households (id) on delete cascade,
    status       varchar(10) not null check (status in ('DRAFT', 'APPROVED')),
    request_json text        not null,
    plan_json    text        not null,
    created_by   uuid        references users (id) on delete set null,
    created_at   timestamptz not null,
    approved_by  uuid        references users (id) on delete set null,
    approved_at  timestamptz,
    version      bigint      not null default 0,
    check ((status = 'APPROVED') = (approved_at is not null))
);
create index meal_plans_household_idx on meal_plans (household_id, created_at desc);
