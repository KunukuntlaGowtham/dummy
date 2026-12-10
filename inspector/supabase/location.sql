-- Gowtham: WHO / WHICH PHONE / WHERE. Paste ALL of this into Supabase -> SQL Editor -> Run.
-- Safe to run again. Run setup.sql and admin_controls.sql first (this builds on them).
--
-- What it adds:
--   * each phone reports its model, Android version, app build, and - once its user has agreed
--     and granted the Android location permission - its location (lat / lon / accuracy / time)
--   * the admin app shows all of it per phone, with an "Open in Maps" link
--   * the phone writes only its OWN row (report_location is the signed-in user's own device);
--     only admins can read everyone's (admin_list_devices)
--
-- The app asks the person to allow location and tells them it is shared with the admin; without
-- it the app does not run. Nothing here reads a location the phone has not sent.

-- ---- where each phone is, kept on its licence row ----
alter table public.license_devices add column if not exists android     text;
alter table public.license_devices add column if not exists app_version text;
alter table public.license_devices add column if not exists lat     double precision;
alter table public.license_devices add column if not exists lon     double precision;
alter table public.license_devices add column if not exists loc_acc double precision;   -- metres
alter table public.license_devices add column if not exists loc_at  timestamptz;         -- when that fix was taken

-- ---- the phone reports its own details and location (the signed-in user's own device only) ----
create or replace function public.report_location(
    p_device  text,
    p_model   text default '',
    p_android text default '',
    p_app     text default '',
    p_lat     double precision default null,
    p_lon     double precision default null,
    p_acc     double precision default null)
returns void language plpgsql security definer set search_path = public as $$
declare uid uuid := auth.uid();
begin
  if uid is null or p_device is null or length(p_device) < 8 then return; end if;
  update public.license_devices set
      last_seen   = now(),
      model       = coalesce(nullif(p_model,   ''), model),
      android     = coalesce(nullif(p_android, ''), android),
      app_version = coalesce(nullif(p_app,     ''), app_version),
      lat     = coalesce(p_lat, lat),
      lon     = coalesce(p_lon, lon),
      loc_acc = coalesce(p_acc, loc_acc),
      loc_at  = case when p_lat is not null and p_lon is not null then now() else loc_at end
    where user_id = uid and device_id = p_device;
end $$;
revoke all on function public.report_location(text, text, text, text, double precision, double precision, double precision) from public, anon;
grant execute on function public.report_location(text, text, text, text, double precision, double precision, double precision) to authenticated;

-- ---- the admin app's list, now with android / app build / location (replaces the earlier one) ----
drop function if exists public.admin_list_devices();
create function public.admin_list_devices()
returns table (email text, model text, device_id text, first_seen timestamptz, last_seen timestamptz,
               revoked boolean, stopped boolean, buttons_off text[], admin_message text,
               active boolean, max_devices int,
               android text, app_version text,
               lat double precision, lon double precision, loc_acc double precision, loc_at timestamptz)
language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'Not an admin'; end if;
  return query
    select lower(u.email)::text, coalesce(d.model, '')::text, d.device_id::text, d.first_seen, d.last_seen,
           d.revoked, d.stopped, d.buttons_off, d.admin_message::text,
           coalesce(l.active, false), coalesce(l.max_devices, 0),
           coalesce(d.android, '')::text, coalesce(d.app_version, '')::text,
           d.lat, d.lon, d.loc_acc, d.loc_at
    from public.license_devices d
    join auth.users u on u.id = d.user_id
    left join public.licenses l on lower(l.email) = lower(u.email)
    order by d.last_seen desc;
end $$;
revoke all on function public.admin_list_devices() from public, anon;
grant execute on function public.admin_list_devices() to authenticated;

-- ============ reminders ============
--  where is everyone:   select lower(u.email), d.model, d.lat, d.lon, d.loc_at from public.license_devices d
--                         join auth.users u on u.id = d.user_id order by d.loc_at desc nulls last;
--  one phone on a map:  https://www.google.com/maps?q=<lat>,<lon>
