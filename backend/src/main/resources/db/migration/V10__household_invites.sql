-- Invite codes are single-household, time-limited credentials. Only the digest
-- is persisted so a database read cannot be used to recover an active code.
create table household_invites (
    id           uuid primary key,
    household_id uuid         not null references households (id) on delete cascade,
    created_by   uuid         not null references users (id) on delete cascade,
    code_hash    varchar(64)  not null unique,
    created_at   timestamptz  not null,
    expires_at   timestamptz  not null,
    revoked_at   timestamptz
);

create index household_invites_active_idx on household_invites (household_id, expires_at)
    where revoked_at is null;