BEGIN;

SELECT plan(31);

-- 1-7: Schema objects exist
SELECT has_table('public', 'platform_settings', 'platform_settings table exists');
SELECT has_table('public', 'delivery_zones', 'delivery_zones table exists');
SELECT has_table('public', 'campus_locations', 'campus_locations table exists');
SELECT has_table('public', 'profiles', 'profiles table exists');
SELECT has_function('private', 'current_user_role', 'private.current_user_role() exists');
SELECT has_function('private', 'is_admin', 'private.is_admin() exists');
SELECT has_function('private', 'is_approved_rider', 'private.is_approved_rider() exists');

-- 8-9: platform_settings singleton defaults and constraint
SELECT results_eq(
  $$SELECT default_commission_bps, service_fee_pesewas, rider_pay_share_bps, max_cod_order_pesewas, rider_cash_limit_pesewas, currency FROM public.platform_settings WHERE id = 1$$,
  $$VALUES (1500, 200, 8000, 10000, 30000, 'GHS'::text)$$,
  'platform_settings singleton row id=1 has expected defaults'
);

SELECT throws_ok(
  $$INSERT INTO public.platform_settings (id) VALUES (2)$$,
  '23514',
  NULL,
  'platform_settings rejects id != 1'
);

-- 10: delivery_zones default rows
SELECT results_eq(
  $$SELECT code, delivery_fee_pesewas FROM public.delivery_zones WHERE code IN ('on_campus', 'near_environs', 'outer_environs') ORDER BY delivery_fee_pesewas$$,
  $$VALUES ('on_campus'::text, 500), ('near_environs'::text, 1000), ('outer_environs'::text, 1500)$$,
  'default delivery_zones exist with expected pesewa fees'
);

-- Seed-safe test fixtures inside transaction
INSERT INTO public.campus_locations (zone_id, name, location_type, landmark_notes, is_active, sort_order)
SELECT
  dz.id,
  v.name,
  v.location_type,
  v.notes,
  v.is_active,
  v.sort_order
FROM public.delivery_zones dz
CROSS JOIN (
  VALUES
    ('Test Active Hostel A', 'hostel', 'Near main gate', true, 1),
    ('Test Inactive Gate B', 'gate', 'Closed gate', false, 2)
) AS v(name, location_type, notes, is_active, sort_order)
WHERE dz.code = 'on_campus';

-- Create fixture auth.users (User A attempts metadata role escalation)
INSERT INTO auth.users (
  id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at
) VALUES
(
  '11111111-1111-1111-1111-111111111101',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_escalation_a@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"role":"admin","full_name":"Escalation Tester"}'::jsonb,
  now(),
  now()
),
(
  '11111111-1111-1111-1111-111111111102',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_customer_b@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Customer B"}'::jsonb,
  now(),
  now()
),
(
  '11111111-1111-1111-1111-111111111103',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_admin_c@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Admin C"}'::jsonb,
  now(),
  now()
);

-- Promote Admin C as postgres
UPDATE public.profiles
SET role = 'admin'
WHERE id = '11111111-1111-1111-1111-111111111103';

-- 11-12: Review Focus #1 (auth metadata escalation ignored)
SELECT is(
  (SELECT role FROM public.profiles WHERE id = '11111111-1111-1111-1111-111111111101'),
  'customer',
  'signup with raw_user_meta_data role=admin still creates profile with role=customer'
);

SELECT is(
  (SELECT is_active FROM public.profiles WHERE id = '11111111-1111-1111-1111-111111111101'),
  true,
  'newly created profile is active by default'
);

-- 13-16: Anon role checks
SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);

SELECT is(
  (SELECT count(*)::int FROM public.delivery_zones WHERE code IN ('on_campus', 'near_environs', 'outer_environs')),
  3,
  'anon can SELECT active default delivery_zones'
);

SELECT results_eq(
  $$SELECT name FROM public.campus_locations WHERE name IN ('Test Active Hostel A', 'Test Inactive Gate B')$$,
  $$VALUES ('Test Active Hostel A'::text)$$,
  'anon can SELECT active campus_locations but not inactive ones'
);

SELECT is(
  (SELECT count(*)::int FROM public.profiles),
  0,
  'anon gets 0 rows when querying profiles'
);

SELECT throws_ok(
  $$SELECT private.is_admin()$$,
  '42501',
  NULL,
  'anon cannot execute private.is_admin()'
);

RESET ROLE;

-- 17-25: Authenticated Customer (User A) checks & Review Focus #1 (column escalation)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111101', true);
SELECT set_config('request.jwt.claims', '{"sub":"11111111-1111-1111-1111-111111111101","role":"authenticated"}', true);

SELECT is(
  private.current_user_role(),
  'customer',
  'private.current_user_role() returns customer for User A'
);

SELECT is(
  private.is_admin(),
  false,
  'private.is_admin() returns false for User A'
);

SELECT is(
  (SELECT count(*)::int FROM public.profiles WHERE id = '11111111-1111-1111-1111-111111111101'),
  1,
  'authenticated user can SELECT own profile'
);

SELECT is(
  (SELECT count(*)::int FROM public.profiles WHERE id = '11111111-1111-1111-1111-111111111102'),
  0,
  'authenticated user cannot SELECT another user profile'
);

SELECT throws_ok(
  $$UPDATE public.profiles SET role = 'admin' WHERE id = '11111111-1111-1111-1111-111111111101'$$,
  '42501',
  NULL,
  'authenticated user cannot escalate own profiles.role to admin'
);

SELECT throws_ok(
  $$UPDATE public.profiles SET is_active = false WHERE id = '11111111-1111-1111-1111-111111111101'$$,
  '42501',
  NULL,
  'authenticated user cannot modify own profiles.is_active'
);

SELECT lives_ok(
  $$UPDATE public.profiles
    SET full_name = 'Updated User A',
        phone = '0241234567',
        default_location_id = (SELECT id FROM public.campus_locations WHERE name = 'Test Active Hostel A')
    WHERE id = '11111111-1111-1111-1111-111111111101'$$,
  'authenticated user can update own full_name, phone, and default_location_id'
);

SELECT results_eq(
  $$SELECT full_name, phone, role, is_active FROM public.profiles WHERE id = '11111111-1111-1111-1111-111111111101'$$,
  $$VALUES ('Updated User A'::text, '0241234567'::text, 'customer'::text, true)$$,
  'own profile update persisted safe columns without changing role or is_active'
);

UPDATE public.platform_settings SET service_fee_pesewas = 999 WHERE id = 1;
SELECT is(
  (SELECT service_fee_pesewas FROM public.platform_settings WHERE id = 1),
  200,
  'non-admin authenticated user cannot update platform_settings'
);

RESET ROLE;

-- 26-31: Admin checks
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111103', true);
SELECT set_config('request.jwt.claims', '{"sub":"11111111-1111-1111-1111-111111111103","role":"authenticated"}', true);

SELECT is(
  private.is_admin(),
  true,
  'private.is_admin() returns true for Admin C'
);

SELECT is(
  (SELECT count(*)::int FROM public.profiles WHERE id IN (
    '11111111-1111-1111-1111-111111111101',
    '11111111-1111-1111-1111-111111111102',
    '11111111-1111-1111-1111-111111111103'
  )),
  3,
  'admin can SELECT all profiles'
);

SELECT lives_ok(
  $$UPDATE public.platform_settings SET service_fee_pesewas = 250 WHERE id = 1$$,
  'admin can UPDATE platform_settings'
);

SELECT is(
  (SELECT service_fee_pesewas FROM public.platform_settings WHERE id = 1),
  250,
  'platform_settings update by admin persisted'
);

SELECT lives_ok(
  $$UPDATE public.profiles SET role = 'vendor' WHERE id = '11111111-1111-1111-1111-111111111102'$$,
  'admin can update another user role'
);

SELECT is(
  (SELECT role FROM public.profiles WHERE id = '11111111-1111-1111-1111-111111111102'),
  'vendor',
  'admin role update persisted on target profile'
);

RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
