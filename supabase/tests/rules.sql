-- Rules that must hold whatever the app on the phone does.
-- Run on a scratch database that has the migration applied; everything rolls back.
begin;
create schema testing;

create function testing.login(uid uuid) returns void language plpgsql as $$
begin
  perform set_config('request.uid', uid::text, true);                                     -- local stub
  perform set_config('request.jwt.claims', json_build_object('sub', uid)::text, true);    -- Supabase
end $$;
create function testing.fails(q text) returns boolean language plpgsql as $$
begin execute q; return false; exception when others then return true; end $$;
create function testing.affects(q text) returns bigint language plpgsql as $$
declare n bigint; begin execute q; get diagnostics n = row_count; return n; end $$;
grant usage on schema testing to authenticated;
grant execute on all functions in schema testing to authenticated;

insert into auth.users (id) values
  ('00000000-0000-0000-0000-0000000000a1'), ('00000000-0000-0000-0000-0000000000b1'), ('00000000-0000-0000-0000-0000000000c1');
insert into public.spaces (id) values
  ('10000000-0000-0000-0000-000000000001'), ('10000000-0000-0000-0000-000000000002');
insert into public.members (id, space_id, slot, name) values
  ('a0000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000001', 1, 'A'),
  ('b0000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000001', 2, 'B'),
  ('c0000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000002', 1, 'C');

-- linking: a code works once, in any letter case, with or without the dash
do $$
declare code text := private.new_link_code('a0000000-0000-0000-0000-000000000001', '1 hour');
begin
  assert code ~ '^[A-Z2-9]{5}-[A-Z2-9]{5}$', 'code format';
  assert (select count(*) from public.link_peek(lower(replace(code, '-', ' ')))) = 1, 'peek ignores case and dash';
  assert (select count(*) from public.link_peek('AAAAA-AAAAA')) = 0, 'wrong code';
  assert public.link_use(code, '00000000-0000-0000-0000-0000000000a1'), 'first use';
  assert not public.link_use(code, '00000000-0000-0000-0000-0000000000c1'), 'second use refused';
  code := private.new_link_code('b0000000-0000-0000-0000-000000000001', '-1 second');
  assert not public.link_use(code, '00000000-0000-0000-0000-0000000000b1'), 'expired code refused';
end $$;
update public.members set user_id = '00000000-0000-0000-0000-0000000000b1' where name = 'B';
update public.members set user_id = '00000000-0000-0000-0000-0000000000c1' where name = 'C';

-- A builds a tree and some tasks
select testing.login('00000000-0000-0000-0000-0000000000a1');
set local role authenticated;
insert into public.goals (id, level, title, period) values ('90000000-0000-0000-0000-000000000001', 'big', 'big', '2027-12-01');
insert into public.goals (id, parent_id, level, title, period) values
  ('90000000-0000-0000-0000-000000000002', '90000000-0000-0000-0000-000000000001', 'month', 'month', '2027-01-01');
insert into public.goals (id, parent_id, level, title, period) values
  ('90000000-0000-0000-0000-000000000003', '90000000-0000-0000-0000-000000000002', 'week', 'week', '2027-01-04');
insert into public.tasks (id, title, owner_id, start_on) values
  ('70000000-0000-0000-0000-000000000001', 'mine', 'a0000000-0000-0000-0000-000000000001', '2026-01-01'),
  ('70000000-0000-0000-0000-000000000002', 'theirs', 'b0000000-0000-0000-0000-000000000001', '2026-01-01'),
  ('70000000-0000-0000-0000-000000000003', 'together', null, '2026-01-01');
insert into public.tasks (id, title, owner_id, start_on, weekdays) values
  ('70000000-0000-0000-0000-000000000004', 'not today', null, '2026-01-01',
   array[(extract(isodow from (now() at time zone 'Asia/Bangkok')::date + 1))::smallint]);

do $$
declare today date := (now() at time zone 'Asia/Bangkok')::date;
begin
  assert testing.fails($q$insert into public.goals (parent_id, level, title, period)
    values ('90000000-0000-0000-0000-000000000001', 'week', 'x', '2027-01-04')$q$), 'week cannot sit under big';
  assert testing.fails($q$insert into public.goals (level, title, period) values ('big', '  ', '2027-01-01')$q$), 'blank title';
  assert testing.fails(format('insert into public.completions (task_id, day) values (%L, %L)', '70000000-0000-0000-0000-000000000002', today)), 'cannot tick for the other person';
  assert testing.fails(format('insert into public.completions (task_id, day) values (%L, %L)', '70000000-0000-0000-0000-000000000001', today + 1)), 'cannot tick tomorrow';
  assert testing.fails(format('insert into public.completions (task_id, day) values (%L, %L)', '70000000-0000-0000-0000-000000000004', today)), 'cannot tick a day it is not due';
  assert testing.fails(format('insert into public.completions (task_id, day, done_by) values (%L, %L, %L)', '70000000-0000-0000-0000-000000000003', today, 'b0000000-0000-0000-0000-000000000001')), 'cannot sign as the other person';
  assert testing.affects($q$update public.members set name = 'x' where name = 'B'$q$) = 0, 'cannot edit the other profile';
  assert testing.fails($q$update public.members set user_id = null$q$), 'cannot touch user_id';
  assert testing.fails($q$select * from public.push_subs$q$), 'endpoints stay hidden';
  assert testing.fails($q$select * from private.config$q$), 'secrets stay hidden';
  assert testing.fails($q$select public.push_config()$q$), 'secrets stay hidden through rpc';
  assert testing.fails($q$select public.link_use('x', null)$q$), 'link_use is server only';
  assert testing.fails($q$select public.push_claim()$q$), 'push_claim is server only';
  assert testing.fails($q$select private.new_link_code('a0000000-0000-0000-0000-000000000001', '1 day')$q$), 'new_link_code is internal';
  assert public.nudge('70000000-0000-0000-0000-000000000002') = 'no_device', 'nudge without a phone';
end $$;

-- an outsider sees and changes nothing
select testing.login('00000000-0000-0000-0000-0000000000c1');
do $$
begin
  assert (select count(*) from public.goals) = 0 and (select count(*) from public.tasks) = 0, 'outsider reads nothing';
  assert (select count(*) from public.members) = 1, 'outsider sees only themself';
  assert testing.affects('delete from public.tasks') = 0, 'outsider deletes nothing';
  assert testing.fails($q$insert into public.goals (parent_id, level, title, period)
    values ('90000000-0000-0000-0000-000000000001', 'month', 'x', '2027-01-01')$q$), 'outsider cannot attach to the tree';
  assert testing.fails($q$select public.create_link_code('a0000000-0000-0000-0000-000000000001')$q$), 'outsider cannot mint a code';
  assert testing.fails($q$select public.nudge('70000000-0000-0000-0000-000000000002')$q$), 'outsider cannot nudge';
end $$;

-- B turns notifications on, A ticks
select testing.login('00000000-0000-0000-0000-0000000000b1');
select public.save_push_sub('https://push.test/b', 'k', 'a');
select testing.login('00000000-0000-0000-0000-0000000000a1');
insert into public.completions (task_id, day) select t, (now() at time zone 'Asia/Bangkok')::date
  from unnest(array['70000000-0000-0000-0000-000000000001', '70000000-0000-0000-0000-000000000003']::uuid[]) t;
reset role;
do $$
declare c jsonb;
begin
  assert (select count(*) from private.outbox where kind = 'done') = 2, 'two messages queued for B, none for A';
  assert public.push_claim() = '[]', 'held back while a mis-tap can still be undone';
  update private.outbox set not_before = now();
  c := public.push_claim();
  assert jsonb_array_length(c) = 1 and jsonb_array_length(c -> 0 -> 'items') = 2, 'grouped into one delivery';
  assert c -> 0 ->> 'partner' = 'A' and (c -> 0 -> 'stats' ->> 'my_left')::int = 1, 'carries who and what is left';
  assert public.push_claim() = '[]', 'never sent twice';
end $$;

-- untick after it was sent, tick again: no second message. Mis-tap: no message at all.
set local role authenticated;
delete from public.completions where task_id = '70000000-0000-0000-0000-000000000003';
insert into public.completions (task_id, day) values ('70000000-0000-0000-0000-000000000003', (now() at time zone 'Asia/Bangkok')::date);
reset role;
do $$ begin assert (select count(*) from private.outbox where kind = 'done') = 2, 're-tick stays quiet'; end $$;
delete from private.outbox;
set local role authenticated;
delete from public.completions where task_id = '70000000-0000-0000-0000-000000000003';
insert into public.completions (task_id, day) values ('70000000-0000-0000-0000-000000000003', (now() at time zone 'Asia/Bangkok')::date);
delete from public.completions where task_id = '70000000-0000-0000-0000-000000000003';
do $$ begin
  assert public.nudge('70000000-0000-0000-0000-000000000002') = 'sent', 'nudge goes out';
  assert public.nudge('70000000-0000-0000-0000-000000000002') = 'already', 'one nudge per task per hour';
  assert public.nudge('70000000-0000-0000-0000-000000000001') = 'not_due', 'no nudge for a finished task';
end $$;
reset role;
do $$ begin assert (select count(*) from private.outbox where kind = 'done') = 0, 'mis-tap tells nobody'; end $$;

-- reminders: due once, only inside their window, only to people who want them
delete from private.outbox;
update public.members set morning_at = (now() at time zone 'Asia/Bangkok')::time - interval '1 minute', evening_on = false where name = 'B';
update public.tasks set remind_at = (now() at time zone 'Asia/Bangkok')::time - interval '1 minute', created_at = now() - interval '1 day'
  where title in ('mine', 'theirs');
select private.tick();
select private.tick();
do $$ begin
  assert (select count(*) from private.outbox where kind = 'morning') = 1, 'morning once';
  assert (select count(*) from private.outbox where kind = 'task') = 1, 'task reminder only for the open task';
  assert (select count(*) from private.outbox where kind = 'evening') = 0, 'evening is off';
end $$;
delete from private.outbox;
update public.members set morning_at = (now() at time zone 'Asia/Bangkok')::time - interval '2 hours' where name = 'B';
update public.tasks set remind_at = (now() at time zone 'Asia/Bangkok')::time - interval '2 hours';
select private.tick();
do $$ begin assert (select count(*) from private.outbox) = 0, 'late reminders are dropped'; end $$;

rollback;
\echo all rules hold
