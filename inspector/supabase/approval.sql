-- Gowtham: THE ADMIN APPROVES EACH NEW PERSON. Paste ALL of this into Supabase -> SQL Editor -> Run.
-- Safe to run again. Run setup.sql, admin_controls.sql and location.sql first (this builds on them).
--
-- What it does:
--   * anyone can make an account in the app now - but it does nothing until you approve it
--   * a new person types their name in the app and asks for access; the app then waits
--   * the admin app lists every request (name, email, phone) with Approve / Deny, and its phone
--     notification says when a new one comes in
--   * Approve = the email goes on the licence list (with the name) and that phone opens within
--     seconds; Deny = it stays locked (you can still approve it later from the admin app)
--   * emails you put on the licence list yourself still work at once, with no request
--
-- In Supabase -> Authentication -> Sign In / Providers, "Allow new users to sign up" must be ON
-- (anyone may make an account; only you decide who may use the app).

-- ---- the person's name, on the licence too (shown in the admin app's list) ----
alter table public.licenses add column if not exists name text;

-- (the columns location.sql adds - here too, so this file never fails on a missing one)
alter table public.license_devices add column if not exists android     text;
alter table public.license_devices add column if not exists app_version text;
alter table public.license_devices add column if not exists lat     double precision;
alter table public.license_devices add column if not exists lon     double precision;
alter table public.license_devices add column if not exists loc_acc double precision;
alter table public.license_devices add column if not exists loc_at  timestamptz;

-- ---- the requests: one per login (closed to the app: RLS on, no policies - only the functions below) ----
create table if not exists public.access_requests (
  user_id      uuid primary key references auth.users on delete cascade,
  email        text not null,
  name         text not null,
  model        text,
  device_id    text,
  status       text not null default 'pending',     -- pending | approved | denied
  requested_at timestamptz not null default now(),
  decided_at   timestamptz
);
alter table public.access_requests enable row level security;

-- ---- sign-ups open: an account alone can do nothing (check_license below says "ask the admin") ----
drop trigger if exists only_licensed_signups on auth.users;

-- ---- the person asks (their own login only; asking again updates the name, never reopens a "no") ----
create or replace function public.request_access(p_name text, p_device text default '', p_model text default '')
returns jsonb language plpgsql security definer set search_path = public as $$
declare
  uid  uuid := auth.uid();
  mail text := lower(coalesce(auth.jwt() ->> 'email', ''));
  nm   text := left(btrim(coalesce(p_name, '')), 60);
  st   text;
begin
  if uid is null then return jsonb_build_object('ok', false, 'message', 'Sign in again'); end if;
  if length(nm) < 2 then return jsonb_build_object('ok', false, 'message', 'Type your name'); end if;
  select status into st from public.access_requests where user_id = uid;
  if st = 'denied' then
    return jsonb_build_object('ok', false, 'message', 'The admin did not approve this login', 'access', 'denied');
  end if;
  insert into public.access_requests (user_id, email, name, model, device_id)
    values (uid, mail, nm, nullif(left(coalesce(p_model, ''), 80), ''), nullif(left(coalesce(p_device, ''), 80), ''))
    on conflict (user_id) do update
      set name = excluded.name, model = excluded.model, device_id = excluded.device_id;
  return jsonb_build_object('ok', true, 'access', coalesce(st, 'pending'));
end $$;
revoke all on function public.request_access(text, text, text) from public, anon;
grant execute on function public.request_access(text, text, text) to authenticated;

-- ---- check_license: as before, and a login with no licence is told whether it is waiting ----
-- (replaces the one in admin_controls.sql; everything a licensed phone gets is unchanged)
create or replace function public.check_license(p_device text, p_model text default '')
returns jsonb language plpgsql security definer set search_path = public as $$
declare
  uid  uuid := auth.uid();
  mail text := lower(coalesce(auth.jwt() ->> 'email', ''));
  lic  public.licenses%rowtype;
  dev  public.license_devices%rowtype;
  req  public.access_requests%rowtype;
  n    int;
  why  text;
  wait text;    -- need | pending | denied: a login the admin hasn't approved (yet)
begin
  if uid is null or p_device is null or length(p_device) < 8 then
    return jsonb_build_object('ok', false, 'message', 'Sign in again');
  end if;
  if (select value from public.app_config where key = 'kill') = 'on' then
    why := 'The app is switched off for now';
  else
    select * into lic from public.licenses where lower(email) = mail;
    if not found or not lic.active then
      select * into req from public.access_requests where user_id = uid;
      if not found then
        wait := 'need';    why := 'Ask the admin for access';
      elsif req.status = 'pending' then
        wait := 'pending'; why := 'Waiting for the admin to approve';
      elsif req.status = 'denied' then
        wait := 'denied';  why := 'The admin did not approve this login';
      else
        why := 'This login has no licence';      -- approved once, removed since
      end if;
    elsif lic.expires_at is not null and lic.expires_at < now() then
      why := 'Your licence has ended';
    else
      select * into dev from public.license_devices where user_id = uid and device_id = p_device;
      if found then
        if dev.revoked then
          why := 'This phone was removed from your licence';
        else
          update public.license_devices set last_seen = now(), model = p_model where user_id = uid and device_id = p_device;
        end if;
      else
        select count(*) into n from public.license_devices where user_id = uid and not revoked;
        if n >= lic.max_devices then
          why := 'This licence is already on ' || lic.max_devices || ' phones';
        else
          insert into public.license_devices (user_id, device_id, model) values (uid, p_device, p_model);
        end if;
      end if;
    end if;
  end if;
  -- A phone waiting for approval asks every few seconds: those aren't written to the log.
  if coalesce(wait, '') <> 'pending' then
    insert into public.license_checks (user_id, email, device_id, result, detail)
      values (uid, mail, p_device, case when why is null then 'ok' else coalesce(wait, 'refused') end, why);
  end if;
  if why is not null then
    return jsonb_build_object('ok', false, 'message', why)
        || case when wait is null then '{}'::jsonb else jsonb_build_object('access', wait) end;
  end if;
  return jsonb_build_object('ok', true) || public.orders_for(uid, p_device);
end $$;
revoke all on function public.check_license(text, text) from public, anon;
grant execute on function public.check_license(text, text) to authenticated;

-- ======================= the admin app's calls (only admins) =======================

-- The requests: everyone waiting first, then the ones decided in the last 30 days.
drop function if exists public.admin_list_requests();
create function public.admin_list_requests()
returns table (user_id uuid, email text, name text, model text, status text,
               requested_at timestamptz, decided_at timestamptz)
language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'Not an admin'; end if;
  return query
    select r.user_id, r.email::text, r.name::text, coalesce(r.model, '')::text, r.status::text,
           r.requested_at, r.decided_at
    from public.access_requests r
    where r.status = 'pending' or r.decided_at > now() - interval '30 days'
    order by (r.status = 'pending') desc, r.requested_at desc;
end $$;
revoke all on function public.admin_list_requests() from public, anon;
grant execute on function public.admin_list_requests() to authenticated;

-- How many wait, the newest, and up to 3 names - the admin app's background check (one small call).
create or replace function public.admin_pending_requests()
returns jsonb language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'Not an admin'; end if;
  return jsonb_build_object(
    'count',  (select count(*) from public.access_requests where status = 'pending'),
    'latest', (select max(requested_at) from public.access_requests where status = 'pending'),
    'names',  (select coalesce(jsonb_agg(t.name), '[]'::jsonb) from (
                 select name from public.access_requests where status = 'pending'
                 order by requested_at desc limit 3) t));
end $$;
revoke all on function public.admin_pending_requests() from public, anon;
grant execute on function public.admin_pending_requests() to authenticated;

-- Approve (the email on the licence list, with the name) or deny one request.
create or replace function public.admin_decide_request(p_user uuid, p_approve boolean)
returns void language plpgsql security definer set search_path = public as $$
declare r public.access_requests%rowtype;
begin
  if not public.is_admin() then raise exception 'Not an admin'; end if;
  select * into r from public.access_requests where user_id = p_user;
  if not found then raise exception 'No such request'; end if;
  update public.access_requests
    set status = case when p_approve then 'approved' else 'denied' end, decided_at = now()
    where user_id = p_user;
  if p_approve then
    -- Matched without case (an email may have been listed with capitals).
    update public.licenses set active = true, name = coalesce(nullif(name, ''), r.name)
      where lower(email) = lower(r.email);
    if not found then
      insert into public.licenses (email, active, name) values (lower(r.email), true, r.name);
    end if;
  end if;
end $$;
revoke all on function public.admin_decide_request(uuid, boolean) from public, anon;
grant execute on function public.admin_decide_request(uuid, boolean) to authenticated;

-- The admin app's list of phones, now with each person's name (replaces the one in location.sql).
drop function if exists public.admin_list_devices();
create function public.admin_list_devices()
returns table (email text, model text, device_id text, first_seen timestamptz, last_seen timestamptz,
               revoked boolean, stopped boolean, buttons_off text[], admin_message text,
               active boolean, max_devices int,
               android text, app_version text,
               lat double precision, lon double precision, loc_acc double precision, loc_at timestamptz,
               name text)
language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'Not an admin'; end if;
  return query
    select lower(u.email)::text, coalesce(d.model, '')::text, d.device_id::text, d.first_seen, d.last_seen,
           d.revoked, d.stopped, d.buttons_off, d.admin_message::text,
           coalesce(l.active, false), coalesce(l.max_devices, 0),
           coalesce(d.android, '')::text, coalesce(d.app_version, '')::text,
           d.lat, d.lon, d.loc_acc, d.loc_at,
           coalesce(l.name, '')::text
    from public.license_devices d
    join auth.users u on u.id = d.user_id
    left join public.licenses l on lower(l.email) = lower(u.email)
    order by d.last_seen desc;
end $$;
revoke all on function public.admin_list_devices() from public, anon;
grant execute on function public.admin_list_devices() to authenticated;

-- ============ reminders ============
--  who is waiting:        select name, email, model, requested_at from public.access_requests where status = 'pending';
--  approve by hand:       select public.admin_decide_request('<user_id>', true);   (as an admin)
--  close sign-ups again:  put back the trigger from setup.sql (only listed emails can make an account)
