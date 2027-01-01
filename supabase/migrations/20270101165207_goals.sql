-- Goals app for two people: shared goal tree, daily tasks, push notifications.

create schema if not exists private;
revoke all on schema private from public, anon;
grant usage on schema private to authenticated, service_role;

create extension if not exists pg_net;
create extension if not exists pg_cron;

-- ---------------------------------------------------------------- tables

create table public.spaces (
  id         uuid primary key default gen_random_uuid(),
  tz         text not null default 'Asia/Bangkok',
  created_at timestamptz not null default now()
);

create table public.members (
  id          uuid primary key default gen_random_uuid(),
  space_id    uuid not null references public.spaces on delete cascade,
  user_id     uuid unique references auth.users on delete set null,
  slot        smallint not null check (slot in (1, 2)),
  name        text not null default '' check (char_length(name) <= 30),
  notify_done boolean not null default true,
  morning_on  boolean not null default true,
  morning_at  time    not null default '07:30',
  evening_on  boolean not null default true,
  evening_at  time    not null default '20:30',
  unique (space_id, slot),
  unique (id, space_id)
);

-- Helpers used by defaults and policies. Security definer so policies on
-- members do not recurse into themselves.
create function private.my_member() returns uuid
language sql stable security definer set search_path = '' as $$
  select id from public.members where user_id = (select auth.uid())
$$;

create function private.my_space() returns uuid
language sql stable security definer set search_path = '' as $$
  select space_id from public.members where user_id = (select auth.uid())
$$;

create table public.goals (
  id         uuid primary key default gen_random_uuid(),
  space_id   uuid not null default private.my_space() references public.spaces on delete cascade,
  parent_id  uuid,
  level      text not null check (level in ('big', 'month', 'week')),
  title      text not null check (char_length(btrim(title)) between 1 and 120),
  owner_id   uuid,                       -- null = both
  period     date not null,              -- big: due month, month: first day, week: Monday
  done_at    timestamptz,                -- only meaningful when nothing sits under it
  done_by    uuid,
  created_at timestamptz not null default now(),
  unique (id, space_id),
  check ((level = 'big') = (parent_id is null)),
  check (level = 'week' or extract(day from period) = 1),
  check (level <> 'week' or extract(isodow from period) = 1),
  foreign key (parent_id, space_id) references public.goals (id, space_id) on delete cascade,
  foreign key (owner_id, space_id) references public.members (id, space_id),
  foreign key (done_by, space_id) references public.members (id, space_id)
);
create index on public.goals (space_id);
create index on public.goals (parent_id);

create table public.tasks (
  id         uuid primary key default gen_random_uuid(),
  space_id   uuid not null default private.my_space() references public.spaces on delete cascade,
  goal_id    uuid,
  title      text not null check (char_length(btrim(title)) between 1 and 120),
  owner_id   uuid,                       -- null = together
  start_on   date not null,
  end_on     date check (end_on >= start_on),
  weekdays   smallint[] not null default '{1,2,3,4,5,6,7}'
             check (cardinality(weekdays) between 1 and 7 and weekdays <@ '{1,2,3,4,5,6,7}'::smallint[]),
  remind_at  time,
  created_at timestamptz not null default now(),
  unique (id, space_id),
  foreign key (goal_id, space_id) references public.goals (id, space_id) on delete cascade,
  foreign key (owner_id, space_id) references public.members (id, space_id)
);
create index on public.tasks (space_id);
create index on public.tasks (goal_id);

create table public.completions (
  task_id  uuid not null,
  day      date not null,
  space_id uuid not null default private.my_space(),
  done_by  uuid not null default private.my_member(),
  done_at  timestamptz not null default now(),
  primary key (task_id, day),
  foreign key (task_id, space_id) references public.tasks (id, space_id) on delete cascade,
  foreign key (done_by, space_id) references public.members (id, space_id)
);
create index on public.completions (space_id, day);

create table public.push_subs (
  endpoint   text primary key check (endpoint like 'https://%'),
  member_id  uuid not null references public.members on delete cascade,
  p256dh     text not null,
  auth       text not null,
  created_at timestamptz not null default now()
);
create index on public.push_subs (member_id);

create table private.link_codes (
  code_hash  text primary key,
  member_id  uuid not null references public.members on delete cascade,
  expires_at timestamptz not null,
  used_at    timestamptz
);

create table private.config (key text primary key, value text not null);

create table private.outbox (
  id         bigint generated always as identity primary key,
  recipient  uuid not null references public.members on delete cascade,
  kind       text not null,
  payload    jsonb not null default '{}',
  dedupe     text,
  created_at timestamptz not null default now(),
  not_before timestamptz not null default now(),
  sent_at    timestamptz,
  attempts   int not null default 0,
  unique (recipient, dedupe)
);
create index on private.outbox (not_before) where sent_at is null;

-- ---------------------------------------------------------------- rules

create function private.occurs(t public.tasks, d date) returns boolean
language sql immutable set search_path = '' as $$
  select d >= t.start_on and (t.end_on is null or d <= t.end_on)
     and extract(isodow from d)::smallint = any (t.weekdays)
$$;

create function private.today(space uuid) returns date
language sql stable security definer set search_path = '' as $$
  select (now() at time zone tz)::date from public.spaces where id = space
$$;

-- May the signed-in person tick this task on this day?
create function private.can_tick(task uuid, d date) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.tasks t
    where t.id = task and t.space_id = private.my_space()
      and (t.owner_id is null or t.owner_id = private.my_member())
      and private.occurs(t, d)
      and d <= private.today(t.space_id)
  )
$$;

create function private.check_goal_parent() returns trigger
language plpgsql security definer set search_path = '' as $$
declare p text;
begin
  if new.level = 'big' then return new; end if;
  select level into p from public.goals where id = new.parent_id;
  if (new.level = 'month' and p is distinct from 'big')
     or (new.level = 'week' and p is distinct from 'month') then
    raise exception 'goal level % cannot sit under %', new.level, p using errcode = '23514';
  end if;
  return new;
end $$;
create trigger goals_parent before insert or update of parent_id, level on public.goals
  for each row execute function private.check_goal_parent();

alter table public.spaces      enable row level security;
alter table public.members     enable row level security;
alter table public.goals       enable row level security;
alter table public.tasks       enable row level security;
alter table public.completions enable row level security;
alter table public.push_subs   enable row level security;
alter table private.link_codes enable row level security;
alter table private.config     enable row level security;
alter table private.outbox     enable row level security;

revoke all on public.spaces, public.members, public.goals, public.tasks,
              public.completions, public.push_subs from anon, authenticated;

grant select on public.spaces, public.members, public.goals, public.tasks, public.completions to authenticated;
grant update (name, notify_done, morning_on, morning_at, evening_on, evening_at) on public.members to authenticated;
grant insert (id, parent_id, level, title, owner_id, period) on public.goals to authenticated;
grant update (title, owner_id, period, done_at, done_by) on public.goals to authenticated;
grant delete on public.goals to authenticated;
grant insert (id, goal_id, title, owner_id, start_on, end_on, weekdays, remind_at) on public.tasks to authenticated;
grant update (goal_id, title, owner_id, start_on, end_on, weekdays, remind_at) on public.tasks to authenticated;
grant delete on public.tasks to authenticated;
grant insert (task_id, day) on public.completions to authenticated;
grant delete on public.completions to authenticated;

create policy read on public.spaces for select to authenticated using (id = (select private.my_space()));
create policy read on public.members for select to authenticated using (space_id = (select private.my_space()));
create policy edit_self on public.members for update to authenticated
  using (id = (select private.my_member())) with check (id = (select private.my_member()));

create policy read on public.goals for select to authenticated using (space_id = (select private.my_space()));
create policy add on public.goals for insert to authenticated with check (space_id = (select private.my_space()));
create policy edit on public.goals for update to authenticated
  using (space_id = (select private.my_space()))
  with check (space_id = (select private.my_space()) and (done_by is null or done_by in (
    select m.id from public.members m where m.space_id = (select private.my_space()))));
create policy remove on public.goals for delete to authenticated using (space_id = (select private.my_space()));

create policy read on public.tasks for select to authenticated using (space_id = (select private.my_space()));
create policy add on public.tasks for insert to authenticated with check (space_id = (select private.my_space()));
create policy edit on public.tasks for update to authenticated
  using (space_id = (select private.my_space())) with check (space_id = (select private.my_space()));
create policy remove on public.tasks for delete to authenticated using (space_id = (select private.my_space()));

create policy read on public.completions for select to authenticated using (space_id = (select private.my_space()));
create policy tick on public.completions for insert to authenticated
  with check (space_id = (select private.my_space()) and done_by = (select private.my_member())
              and private.can_tick(task_id, day));
create policy untick on public.completions for delete to authenticated
  using (space_id = (select private.my_space()) and private.can_tick(task_id, day));

-- ---------------------------------------------------------------- outbox

-- Ask the push function to send what is due. `wait` lets quick taps group up
-- and gives a mis-tap time to be undone before anyone is told.
create function private.kick(wait int) returns void
language plpgsql security definer set search_path = '' as $$
declare u text; s text;
begin
  select value into u from private.config where key = 'push_url';
  select value into s from private.config where key = 'hook_secret';
  if u is null or s is null then return; end if;
  perform net.http_post(
    url := u,
    headers := jsonb_build_object('content-type', 'application/json', 'x-hook-secret', s),
    body := jsonb_build_object('wait', wait));
end $$;

create function private.outbox_added() returns trigger
language plpgsql security definer set search_path = '' as $$
declare w int;
begin
  select ceil(max(extract(epoch from not_before - now())))::int into w from added;
  if w is not null then perform private.kick(greatest(w, 0)); end if;
  return null;
end $$;
create trigger outbox_added after insert on private.outbox
  referencing new table as added for each statement execute function private.outbox_added();

create function private.has_device(m uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.push_subs where member_id = m)
$$;

create function private.on_tick() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if tg_op = 'DELETE' then
    delete from private.outbox
     where dedupe = 'done:' || old.task_id || ':' || old.day and sent_at is null;
    return null;
  end if;
  if new.day = private.today(new.space_id) then
    insert into private.outbox (recipient, kind, payload, dedupe, not_before)
    select m.id, 'done', jsonb_build_object('title', t.title, 'shared', t.owner_id is null),
           'done:' || new.task_id || ':' || new.day, now() + interval '8 seconds'
      from public.members m join public.tasks t on t.id = new.task_id
     where m.space_id = new.space_id and m.id <> new.done_by and m.notify_done and private.has_device(m.id)
    on conflict do nothing;
  end if;
  return null;
end $$;
create trigger completions_notify after insert or delete on public.completions
  for each row execute function private.on_tick();

create function private.on_goal_done() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if new.done_at is null then
    delete from private.outbox where dedupe = 'goal:' || new.id and sent_at is null;
  else
    insert into private.outbox (recipient, kind, payload, dedupe, not_before)
    select m.id, 'goal', jsonb_build_object('title', new.title), 'goal:' || new.id, now() + interval '8 seconds'
      from public.members m
     where m.space_id = new.space_id and m.id is distinct from new.done_by and m.notify_done and private.has_device(m.id)
    on conflict do nothing;
  end if;
  return null;
end $$;
create trigger goals_notify after update of done_at on public.goals
  for each row when (old.done_at is distinct from new.done_at) execute function private.on_goal_done();

-- Where the day stands, seen from one person.
create function private.day_stats(m uuid) returns jsonb
language sql stable security definer set search_path = '' as $$
  with me as (select id, space_id, private.today(space_id) as d from public.members where id = m),
  t as (
    select t.title, t.owner_id, c.task_id is not null as done, t.created_at
      from me join public.tasks t on t.space_id = me.space_id and private.occurs(t, me.d)
      left join public.completions c on c.task_id = t.id and c.day = me.d
  )
  select jsonb_build_object(
    'my_total',      count(*) filter (where owner_id = m or owner_id is null),
    'my_left',       count(*) filter (where (owner_id = m or owner_id is null) and not done),
    'partner_total', count(*) filter (where owner_id <> m),
    'partner_left',  count(*) filter (where owner_id <> m and not done),
    'titles', coalesce((select jsonb_agg(x.title) from (
        select title from t where (owner_id = m or owner_id is null) and not done order by created_at limit 3) x), '[]'))
  from t
$$;

-- Runs every minute: queue reminders that have just come due.
create function private.tick() returns void
language plpgsql security definer set search_path = '' as $$
begin
  insert into private.outbox (recipient, kind, dedupe)
  select m.id, k.kind, k.kind || ':' || n.local::date
    from public.members m
    join public.spaces s on s.id = m.space_id
    cross join lateral (select now() at time zone s.tz as local) n
    cross join lateral (values ('morning', m.morning_on, m.morning_at), ('evening', m.evening_on, m.evening_at)) k (kind, is_on, at)
    cross join lateral (select private.day_stats(m.id) as st) d
   where k.is_on and private.has_device(m.id)
     and n.local >= n.local::date + k.at and n.local < n.local::date + k.at + interval '30 minutes'
     and ((d.st ->> 'my_total')::int > 0 or (k.kind = 'evening' and (d.st ->> 'partner_total')::int > 0))
     and not exists (select 1 from private.outbox o where o.recipient = m.id and o.dedupe = k.kind || ':' || n.local::date)
  on conflict do nothing;

  insert into private.outbox (recipient, kind, payload, dedupe)
  select m.id, 'task', jsonb_build_object('title', t.title, 'shared', t.owner_id is null), 'task:' || t.id || ':' || n.local::date
    from public.tasks t
    join public.spaces s on s.id = t.space_id
    join public.members m on m.space_id = t.space_id and (t.owner_id is null or t.owner_id = m.id)
    cross join lateral (select now() at time zone s.tz as local) n
   where t.remind_at is not null and private.has_device(m.id)
     and private.occurs(t, n.local::date)
     and n.local >= n.local::date + t.remind_at and n.local < n.local::date + t.remind_at + interval '15 minutes'
     and t.created_at < (n.local::date + t.remind_at) at time zone s.tz
     and not exists (select 1 from public.completions c where c.task_id = t.id and c.day = n.local::date)
     and not exists (select 1 from private.outbox o where o.recipient = m.id and o.dedupe = 'task:' || t.id || ':' || n.local::date)
  on conflict do nothing;

  -- Anything the immediate call missed gets another go.
  if exists (select 1 from private.outbox
              where sent_at is null and attempts < 3
                and not_before < now() - interval '30 seconds' and created_at > now() - interval '1 hour') then
    perform private.kick(0);
  end if;
end $$;

-- ---------------------------------------------------------------- calls from the app

create function public.nudge(task uuid) returns text
language plpgsql security definer set search_path = '' as $$
declare me uuid := private.my_member(); t public.tasks; target uuid; d date; n int;
begin
  select * into t from public.tasks where id = task and space_id = private.my_space();
  if me is null or t.id is null then raise exception 'not found' using errcode = 'P0002'; end if;
  d := private.today(t.space_id);
  if not private.occurs(t, d) or exists (select 1 from public.completions where task_id = t.id and day = d) then
    return 'not_due';
  end if;
  select id into target from public.members where space_id = t.space_id and id <> me and (t.owner_id is null or id = t.owner_id);
  if target is null then return 'not_due'; end if;
  if not private.has_device(target) then return 'no_device'; end if;
  insert into private.outbox (recipient, kind, payload, dedupe)
  values (target, 'nudge', jsonb_build_object('title', t.title),
          'nudge:' || t.id || ':' || to_char(now(), 'YYYYMMDDHH24'))
  on conflict do nothing;
  get diagnostics n = row_count;
  return case when n = 1 then 'sent' else 'already' end;
end $$;

create function public.test_push() returns void
language plpgsql security definer set search_path = '' as $$
begin
  if private.my_member() is null then raise exception 'not linked' using errcode = '42501'; end if;
  insert into private.outbox (recipient, kind, dedupe)
  values (private.my_member(), 'test', 'test:' || to_char(now(), 'YYYYMMDDHH24MI'))
  on conflict do nothing;
end $$;

create function public.save_push_sub(endpoint text, p256dh text, auth text) returns void
language plpgsql security definer set search_path = '' as $$
#variable_conflict use_variable
begin
  if private.my_member() is null then raise exception 'not linked' using errcode = '42501'; end if;
  insert into public.push_subs as s (endpoint, member_id, p256dh, auth)
  values (endpoint, private.my_member(), p256dh, auth)
  on conflict on constraint push_subs_pkey do update
    set member_id = excluded.member_id, p256dh = excluded.p256dh, auth = excluded.auth;
end $$;

create function public.drop_push_sub(endpoint text) returns void
language sql security definer set search_path = '' as $$
  delete from public.push_subs s where s.endpoint = drop_push_sub.endpoint and s.member_id = private.my_member()
$$;

-- Which of the two have notifications on (without exposing endpoints).
create function public.devices() returns table (member_id uuid, phones int)
language sql stable security definer set search_path = '' as $$
  select m.id, (select count(*)::int from public.push_subs s where s.member_id = m.id)
    from public.members m where m.space_id = private.my_space()
$$;

create function public.vapid_public_key() returns text
language sql stable security definer set search_path = '' as $$
  select value from private.config where key = 'vapid_public'
$$;

create function private.hash_code(code text) returns text
language sql immutable set search_path = '' as $$
  select encode(extensions.digest(regexp_replace(upper(code), '[^A-Z0-9]', '', 'g'), 'sha256'), 'hex')
$$;

create function private.new_link_code(target uuid, ttl interval) returns text
language plpgsql security definer set search_path = '' as $$
declare alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; b bytea := extensions.gen_random_bytes(10); code text := '';
begin
  for i in 0..9 loop code := code || substr(alphabet, (get_byte(b, i) & 31) + 1, 1); end loop;
  delete from private.link_codes where member_id = target and used_at is null;
  insert into private.link_codes (code_hash, member_id, expires_at) values (private.hash_code(code), target, now() + ttl);
  return substr(code, 1, 5) || '-' || substr(code, 6);
end $$;

-- Either person can make a one-time code for a new phone, for both of them.
create function public.create_link_code(target uuid) returns text
language plpgsql security definer set search_path = '' as $$
begin
  if not exists (select 1 from public.members where id = target and space_id = private.my_space()) then
    raise exception 'not found' using errcode = 'P0002';
  end if;
  return private.new_link_code(target, interval '24 hours');
end $$;

-- ---------------------------------------------------------------- calls from the edge functions

create function public.link_peek(code text) returns table (member_id uuid, user_id uuid, name text, slot smallint)
language sql stable security definer set search_path = '' as $$
  select m.id, m.user_id, m.name, m.slot from private.link_codes c join public.members m on m.id = c.member_id
   where c.code_hash = private.hash_code(code) and c.used_at is null and c.expires_at > now()
$$;

create function public.link_use(code text, uid uuid) returns boolean
language plpgsql security definer set search_path = '' as $$
declare m uuid;
begin
  update private.link_codes set used_at = now()
   where code_hash = private.hash_code(code) and used_at is null and expires_at > now()
   returning member_id into m;
  if m is null then return false; end if;
  update public.members set user_id = uid where id = m and user_id is distinct from uid;
  return true;
end $$;

create function public.push_config() returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_object_agg(key, value) from private.config
$$;

create function public.push_set_vapid(pub text, priv text) returns void
language sql security definer set search_path = '' as $$
  insert into private.config (key, value)
  select * from (values ('vapid_public', pub), ('vapid_private', priv)) v (key, value)
   where not exists (select 1 from private.config where key in ('vapid_public', 'vapid_private'))
$$;

create function public.push_claim() returns jsonb
language sql security definer set search_path = '' as $$
  with due as (
    select id from private.outbox
     where sent_at is null and attempts < 3 and not_before <= now() and created_at > now() - interval '1 hour'
     order by id for update skip locked
  ), claimed as (
    update private.outbox o set sent_at = now(), attempts = attempts + 1
      from due where o.id = due.id returning o.*
  ), per_person as (
    select recipient, jsonb_agg(jsonb_build_object('id', id, 'kind', kind, 'payload', payload) order by id) as items
      from claimed group by recipient
  )
  select coalesce(jsonb_agg(jsonb_build_object(
    'partner', coalesce((select nullif(name, '') from public.members x where x.space_id = m.space_id and x.id <> m.id), 'แฟน'),
    'items', p.items,
    'stats', private.day_stats(m.id),
    'subs', coalesce((select jsonb_agg(jsonb_build_object('endpoint', s.endpoint, 'keys',
              jsonb_build_object('p256dh', s.p256dh, 'auth', s.auth))) from public.push_subs s where s.member_id = m.id), '[]')
  )), '[]')
  from per_person p join public.members m on m.id = p.recipient
$$;

create function public.push_retry(ids bigint[]) returns void
language sql security definer set search_path = '' as $$
  update private.outbox set sent_at = null where id = any (ids)
$$;

create function public.push_gone(dead text[]) returns void
language sql security definer set search_path = '' as $$
  delete from public.push_subs where endpoint = any (dead)
$$;

-- Functions are executable by everyone unless told otherwise.
revoke execute on all functions in schema public from public, anon, authenticated;
revoke execute on all functions in schema private from public, anon, authenticated;
grant execute on function private.my_member(), private.my_space(), private.can_tick(uuid, date) to authenticated;
grant execute on function public.nudge(uuid), public.test_push(), public.save_push_sub(text, text, text),
  public.drop_push_sub(text), public.devices(), public.vapid_public_key(), public.create_link_code(uuid) to authenticated;
grant execute on function public.link_peek(text), public.link_use(text, uuid), public.push_config(),
  public.push_set_vapid(text, text), public.push_claim(), public.push_retry(bigint[]), public.push_gone(text[]) to service_role;

alter publication supabase_realtime add table public.members, public.goals, public.tasks, public.completions;

select cron.schedule('goals-tick', '* * * * *', 'select private.tick()');
select cron.schedule('goals-cleanup', '17 20 * * *', $$
  delete from private.outbox where created_at < now() - interval '30 days';
  delete from private.link_codes where expires_at < now() - interval '7 days';
  delete from cron.job_run_details where end_time < now() - interval '3 days';
$$);
