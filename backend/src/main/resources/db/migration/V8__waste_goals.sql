-- Monthly waste goal (MMF 5): at most one per household, a limit in dollars on the
-- estimated cost of food thrown away each month. Removing the goal deletes the row.
create table waste_goals (
    household_id  uuid           primary key references households (id) on delete cascade,
    monthly_limit numeric(10, 2) not null check (monthly_limit >= 0),
    updated_at    timestamptz    not null
);
