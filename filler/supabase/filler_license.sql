-- TTD Filler: THE LICENCE CHECK. Paste ALL of this into Supabase -> SQL Editor -> Run.
-- Safe to run again. Needs Gowtham's setup.sql run before (the licenses, app_config and
-- license_checks tables) - the same people, the same licences.
--
-- What it does:
--   * TTD Filler asks check_filler() after sign-in and then every 2 hours: may this login use
--     TTD Filler on this phone? (Gowtham asks check_license() every 15 min - that is unchanged.)
--   * no:  no licence / licence switched off (admin "Remove person") / licence ended /
--          kill switch on / "stop everyone" on / this phone blocked / too many phones
--   * TTD Filler's phones are counted on their own (table filler_devices), so the filler on a
--     phone never uses up one of Gowtham's phones; the limit is the licence's max_devices.
--   * a "yes" keeps the app working for 24 h without internet; a "no" locks it at once.
--   * until this file has been run, the app skips the check (the sign-in alone applies).

create table if not exists public.filler_devices (
  user_id    uuid        not null references auth.users(id) on delete cascade,
  device_id  text        not null,
  model      text        not null default '',
  first_seen timestamptz not null default now(),
  last_seen  timestamptz not null default now(),
  revoked    boolean     not null default false,
  primary key (user_id, device_id)
);
alter table public.filler_devices enable row level security;   -- closed: only the function below writes it

create or replace function public.check_filler(p_device text, p_model text default '')
returns jsonb language plpgsql security definer set search_path = public as $$
declare
  uid  uuid := auth.uid();
  mail text := lower(coalesce(auth.jwt() ->> 'email', ''));
  lic  public.licenses%rowtype;
  dev  public.filler_devices%rowtype;
  lim  int;
  n    int;
  why  text;
begin
  if uid is null or p_device is null or length(p_device) < 8 then
    return jsonb_build_object('ok', false, 'message', 'Sign in again');
  end if;
  if coalesce((select value from public.app_config where key = 'kill'), 'off') = 'on' then
    why := 'The app is switched off for now';
  elsif coalesce((select value from public.app_config where key = 'stop_all'), 'off') = 'on' then
    why := 'Stopped by the admin';
  else
    select * into lic from public.licenses where lower(email) = mail;
    if not found or not lic.active then
      why := 'This login has no licence';
    elsif lic.expires_at is not null and lic.expires_at < now() then
      why := 'Your licence has ended';
    else
      lim := coalesce(lic.max_devices, 2);
      select * into dev from public.filler_devices where user_id = uid and device_id = p_device;
      if found then
        if dev.revoked then
          why := 'This phone was removed from your licence';
        else
          update public.filler_devices set last_seen = now(), model = p_model
           where user_id = uid and device_id = p_device;
        end if;
      else
        select count(*) into n from public.filler_devices where user_id = uid and not revoked;
        if n >= lim then
          why := 'TTD Filler is already on ' || lim || ' phones for this licence';
        else
          insert into public.filler_devices (user_id, device_id, model) values (uid, p_device, p_model);
        end if;
      end if;
    end if;
  end if;
  insert into public.license_checks (user_id, email, device_id, result, detail)
    values (uid, mail, 'ttdfiller:' || p_device, case when why is null then 'ok' else 'refused' end, why);
  if why is not null then
    return jsonb_build_object('ok', false, 'message', why);
  end if;
  return jsonb_build_object('ok', true);
end $$;
revoke all on function public.check_filler(text, text) from public, anon;
grant execute on function public.check_filler(text, text) to authenticated;

notify pgrst, 'reload schema';

-- ======================= your everyday commands (run any when you want) =======================
--  who uses TTD Filler:   select u.email, d.model, d.first_seen, d.last_seen, d.revoked
--                           from public.filler_devices d join auth.users u on u.id = d.user_id
--                          order by d.last_seen desc;
--  block / free a phone:  update public.filler_devices set revoked = true  where device_id = '...';
--                         update public.filler_devices set revoked = false where device_id = '...';
--  free all of a person's TTD Filler phones (they sign in again on the ones they use):
--                         delete from public.filler_devices
--                          where user_id = (select id from auth.users where lower(email) = 'friend@example.com');
--  more phones:           update public.licenses set max_devices = 3 where email = 'friend@example.com';
--  recent TTD Filler refusals:
--                         select * from public.license_checks where device_id like 'ttdfiller:%'
--                            and result <> 'ok' order by at desc limit 50;
--  (A person removed in the admin app, a licence ended, the kill switch and "stop everyone"
--   all lock TTD Filler too - at its next check, within 2 hours, or when it is next opened.)
