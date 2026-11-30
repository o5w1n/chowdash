BEGIN;

SELECT plan(51);

-- 1-11: Schema objects exist
SELECT has_table('public', 'vendors', 'vendors table exists');
SELECT has_table('public', 'vendor_staff', 'vendor_staff table exists');
SELECT has_table('public', 'rider_profiles', 'rider_profiles table exists');

SELECT has_function('private', 'is_vendor_staff', ARRAY['bigint'], 'private.is_vendor_staff(bigint) exists');
SELECT has_function('private', 'is_vendor_owner', ARRAY['bigint'], 'private.is_vendor_owner(bigint) exists');
SELECT has_function('private', 'is_approved_rider', 'private.is_approved_rider() exists');

SELECT has_function('public', 'apply_as_rider', ARRAY['text', 'text', 'text'], 'public.apply_as_rider exists');
SELECT has_function(
  'public',
  'apply_as_vendor',
  ARRAY['text', 'text', 'text', 'text[]', 'bigint', 'text', 'text'],
  'public.apply_as_vendor exists'
);
SELECT has_function(
  'public',
  'admin_review_rider_application',
  ARRAY['uuid', 'text', 'text'],
  'public.admin_review_rider_application exists'
);
SELECT has_function(
  'public',
  'admin_review_vendor_application',
  ARRAY['bigint', 'text', 'text'],
  'public.admin_review_vendor_application exists'
);
SELECT has_function(
  'public',
  'admin_set_user_role',
  ARRAY['uuid', 'text', 'bigint'],
  'public.admin_set_user_role exists'
);

-- Seed-safe test fixtures inside transaction
INSERT INTO public.campus_locations (zone_id, name, location_type, landmark_notes, is_active, sort_order)
SELECT
  dz.id,
  'Test Onboarding Hostel',
  'hostel',
  'Near Academic City main road',
  true,
  1
FROM public.delivery_zones AS dz
WHERE dz.code = 'on_campus';

INSERT INTO auth.users (
  id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at
) VALUES
(
  '22222222-2222-2222-2222-222222222201',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_rider_a@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Rider Applicant A"}'::jsonb,
  now(),
  now()
),
(
  '22222222-2222-2222-2222-222222222202',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_vendor_owner_b@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Vendor Owner B"}'::jsonb,
  now(),
  now()
),
(
  '22222222-2222-2222-2222-222222222203',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_vendor_staff_c@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Vendor Staff C"}'::jsonb,
  now(),
  now()
),
(
  '22222222-2222-2222-2222-222222222204',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_customer_d@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Customer D"}'::jsonb,
  now(),
  now()
),
(
  '22222222-2222-2222-2222-222222222205',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_vendor_owner_e@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Vendor Owner E"}'::jsonb,
  now(),
  now()
),
(
  '22222222-2222-2222-2222-222222222206',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_admin_f@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Admin F"}'::jsonb,
  now(),
  now()
);

-- Promote Admin F as postgres
UPDATE public.profiles
SET role = 'admin'
WHERE id = '22222222-2222-2222-2222-222222222206';

-- 12-19: Authenticated Rider Applicant A checks
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222201', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222201","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO public.rider_profiles (user_id, vehicle_type, plate_number)
    VALUES ('22222222-2222-2222-2222-222222222201', 'motorbike', 'GR-0000-26')$$,
  '42501',
  NULL,
  'direct INSERT into rider_profiles by authenticated customer is blocked by RLS'
);

SELECT throws_ok(
  $$INSERT INTO public.vendors (name, slug, campus_location_id)
    VALUES ('Direct Bypass Vendor', 'direct-bypass-vendor', (SELECT id FROM public.campus_locations WHERE name = 'Test Onboarding Hostel'))$$,
  '42501',
  NULL,
  'direct INSERT into vendors by authenticated customer is blocked by RLS'
);

SELECT results_eq(
  $$SELECT approval_status, is_approved, is_online
    FROM public.apply_as_rider('motorbike', 'GR-1234-26', '0240000001')$$,
  $$VALUES ('pending'::text, false, false)$$,
  'apply_as_rider creates pending, unapproved, offline rider_profiles row'
);

SELECT results_eq(
  $$SELECT role, phone FROM public.profiles WHERE id = '22222222-2222-2222-2222-222222222201'$$,
  $$VALUES ('customer'::text, '0240000001'::text)$$,
  'apply_as_rider updates phone without elevating profiles.role'
);

SELECT is(
  private.is_approved_rider(),
  false,
  'private.is_approved_rider() is false while rider application is pending'
);

SELECT throws_ok(
  $$UPDATE public.rider_profiles SET is_online = true WHERE user_id = '22222222-2222-2222-2222-222222222201'$$,
  '42501',
  NULL,
  'pending rider cannot set is_online = true'
);

SELECT throws_ok(
  $$UPDATE public.rider_profiles SET is_approved = true WHERE user_id = '22222222-2222-2222-2222-222222222201'$$,
  '42501',
  NULL,
  'pending rider cannot set is_approved = true'
);

SELECT throws_ok(
  $$UPDATE public.rider_profiles SET cash_on_hand_pesewas = 5000 WHERE user_id = '22222222-2222-2222-2222-222222222201'$$,
  '42501',
  NULL,
  'rider cannot modify cash_on_hand_pesewas directly'
);

RESET ROLE;

-- 20-25: Authenticated Vendor Owner B onboarding & column locks
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222202', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222202","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT approval_status, is_active, is_open
    FROM public.apply_as_vendor(
      'Test Bistro B',
      'test-bistro-b',
      'Campus jollof and grills',
      ARRAY['rice', 'grill'],
      (SELECT id FROM public.campus_locations WHERE name = 'Test Onboarding Hostel'),
      'Ground floor kiosk',
      '0240000002'
    )$$,
  $$VALUES ('pending'::text, false, false)$$,
  'apply_as_vendor creates pending, inactive, closed vendor row'
);

SELECT is(
  (SELECT vs.staff_role
   FROM public.vendor_staff AS vs
   JOIN public.vendors AS v ON v.id = vs.vendor_id
   WHERE v.slug = 'test-bistro-b'
     AND vs.user_id = '22222222-2222-2222-2222-222222222202'),
  'owner',
  'apply_as_vendor inserts caller as owner in vendor_staff'
);

SELECT results_eq(
  $$SELECT role, phone FROM public.profiles WHERE id = '22222222-2222-2222-2222-222222222202'$$,
  $$VALUES ('customer'::text, '0240000002'::text)$$,
  'apply_as_vendor updates phone without elevating profiles.role'
);

SELECT is(
  (SELECT count(*)::int FROM public.vendors WHERE slug = 'test-bistro-b'),
  1,
  'vendor owner can SELECT own pending vendor'
);

SELECT throws_ok(
  $$UPDATE public.vendors SET is_active = true WHERE slug = 'test-bistro-b'$$,
  '42501',
  NULL,
  'vendor owner cannot directly set is_active = true'
);

SELECT throws_ok(
  $$UPDATE public.vendors SET commission_bps = 100 WHERE slug = 'test-bistro-b'$$,
  '42501',
  NULL,
  'vendor owner cannot directly modify commission_bps'
);

RESET ROLE;

-- 26-31: Anon & Customer D isolation + non-admin RPC protection
SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);

SELECT is(
  (SELECT count(*)::int FROM public.vendors WHERE slug = 'test-bistro-b'),
  0,
  'anon cannot SELECT pending vendor'
);

SELECT throws_ok(
  $$SELECT private.is_vendor_staff(1)$$,
  '42501',
  NULL,
  'anon cannot execute private.is_vendor_staff()'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222204', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222204","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.vendors WHERE slug = 'test-bistro-b'),
  0,
  'other authenticated customer cannot SELECT pending vendor'
);

SELECT throws_ok(
  $$SELECT public.admin_review_rider_application('22222222-2222-2222-2222-222222222201', 'approved', NULL)$$,
  '42501',
  NULL,
  'non-admin cannot call admin_review_rider_application'
);

SELECT throws_ok(
  $$SELECT public.admin_review_vendor_application((SELECT id FROM public.vendors WHERE slug = 'test-bistro-b'), 'approved', NULL)$$,
  '42501',
  NULL,
  'non-admin cannot call admin_review_vendor_application'
);

SELECT throws_ok(
  $$SELECT public.admin_set_user_role('22222222-2222-2222-2222-222222222204', 'admin', NULL)$$,
  '42501',
  NULL,
  'non-admin cannot call admin_set_user_role'
);

RESET ROLE;

-- 32-37: Admin F reviews Rider A (approve -> online -> reject -> resubmit)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222206', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222206","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT approval_status, is_approved
    FROM public.admin_review_rider_application('22222222-2222-2222-2222-222222222201', 'approved', NULL)$$,
  $$VALUES ('approved'::text, true)$$,
  'admin_review_rider_application approves rider application'
);

SELECT is(
  (SELECT role FROM public.profiles WHERE id = '22222222-2222-2222-2222-222222222201'),
  'rider',
  'approving rider promotes profiles.role to rider'
);

RESET ROLE;

-- Rider A can now go online
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222201', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222201","role":"authenticated"}', true);

SELECT is(
  private.is_approved_rider(),
  true,
  'private.is_approved_rider() returns true after admin approval'
);

SELECT lives_ok(
  $$UPDATE public.rider_profiles
    SET is_online = true, current_lat = 5.71, current_lng = -0.22, last_location_at = now()
    WHERE user_id = '22222222-2222-2222-2222-222222222201'$$,
  'approved rider can go online and update GPS coordinates'
);

RESET ROLE;

-- Admin F rejects/revokes Rider A -> is_online forced false, resubmission allowed
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222206', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222206","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT approval_status, is_approved, is_online, rejection_reason
    FROM public.admin_review_rider_application('22222222-2222-2222-2222-222222222201', 'rejected', 'Missing helmet')$$,
  $$VALUES ('rejected'::text, false, false, 'Missing helmet'::text)$$,
  'rejecting rider forces is_approved=false, is_online=false, and stores rejection_reason'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222201', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222201","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT approval_status, is_approved, is_online, plate_number, rejection_reason
    FROM public.apply_as_rider('motorbike', 'GR-9999-26', '0240000001')$$,
  $$VALUES ('pending'::text, false, false, 'GR-9999-26'::text, NULL::text)$$,
  'rejected rider can resubmit application via apply_as_rider'
);

RESET ROLE;

-- 38-41: Admin F approves Vendor B
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222206', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222206","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT approval_status, is_active
    FROM public.admin_review_vendor_application(
      (SELECT id FROM public.vendors WHERE slug = 'test-bistro-b'),
      'approved',
      NULL
    )$$,
  $$VALUES ('approved'::text, true)$$,
  'admin_review_vendor_application approves vendor and sets is_active = true'
);

SELECT is(
  (SELECT role FROM public.profiles WHERE id = '22222222-2222-2222-2222-222222222202'),
  'vendor',
  'approving vendor promotes owner profiles.role to vendor'
);

RESET ROLE;

SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);

SELECT is(
  (SELECT count(*)::int FROM public.vendors WHERE slug = 'test-bistro-b'),
  1,
  'anon can SELECT approved and active vendor'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222204', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222204","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.vendors WHERE slug = 'test-bistro-b'),
  1,
  'authenticated customer can SELECT approved and active vendor'
);

RESET ROLE;

-- 42: Vendor Owner E applies and Admin F rejects
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222205', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222205","role":"authenticated"}', true);

SELECT public.apply_as_vendor(
  'Test Kitchen E',
  'test-kitchen-e',
  'Snacks',
  ARRAY['snacks'],
  (SELECT id FROM public.campus_locations WHERE name = 'Test Onboarding Hostel'),
  'Back gate',
  '0240000005'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222206', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222206","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT approval_status, is_active, rejection_reason
    FROM public.admin_review_vendor_application(
      (SELECT id FROM public.vendors WHERE slug = 'test-kitchen-e'),
      'rejected',
      'Incomplete registration'
    )$$,
  $$VALUES ('rejected'::text, false, 'Incomplete registration'::text)$$,
  'admin_review_vendor_application rejects vendor and keeps is_active = false'
);

RESET ROLE;

-- 43-49: Vendor staff permissions (owner vs staff vs other vendor)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222202', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222202","role":"authenticated"}', true);

SELECT lives_ok(
  $$INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
    VALUES (
      (SELECT id FROM public.vendors WHERE slug = 'test-bistro-b'),
      '22222222-2222-2222-2222-222222222203',
      'staff'
    )$$,
  'vendor owner can add staff member to own vendor_staff'
);

SELECT lives_ok(
  $$UPDATE public.vendor_staff
    SET staff_role = 'manager'
    WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-bistro-b')
      AND user_id = '22222222-2222-2222-2222-222222222203'$$,
  'vendor owner can update staff_role between staff and manager on own store'
);

RESET ROLE;

-- Staff C checks
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222203', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222203","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT
      private.is_vendor_staff((SELECT id FROM public.vendors WHERE slug = 'test-bistro-b')),
      private.is_vendor_owner((SELECT id FROM public.vendors WHERE slug = 'test-bistro-b'))$$,
  $$VALUES (true, false)$$,
  'staff member has is_vendor_staff=true and is_vendor_owner=false for own store'
);

SELECT throws_ok(
  $$INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
    VALUES (
      (SELECT id FROM public.vendors WHERE slug = 'test-bistro-b'),
      '22222222-2222-2222-2222-222222222204',
      'staff'
    )$$,
  '42501',
  NULL,
  'non-owner staff/manager cannot add co-workers to vendor_staff'
);

DELETE FROM public.vendor_staff
WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-bistro-b')
  AND user_id = '22222222-2222-2222-2222-222222222202';

RESET ROLE;

SELECT is(
  (SELECT count(*)::int
   FROM public.vendor_staff AS vs
   JOIN public.vendors AS v ON v.id = vs.vendor_id
   WHERE v.slug = 'test-bistro-b'
     AND vs.user_id = '22222222-2222-2222-2222-222222222202'),
  1,
  'non-owner cannot remove owner from vendor_staff'
);

-- Owner B cannot touch Vendor E's staff, and can remove Staff C from own store
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222202', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222202","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
    VALUES (
      (SELECT id FROM public.vendors WHERE slug = 'test-kitchen-e'),
      '22222222-2222-2222-2222-222222222204',
      'staff'
    )$$,
  '42501',
  NULL,
  'vendor owner cannot add staff to another vendor'
);

SELECT lives_ok(
  $$DELETE FROM public.vendor_staff
    WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-bistro-b')
      AND user_id = '22222222-2222-2222-2222-222222222203'$$,
  'vendor owner can remove staff member from own store'
);

RESET ROLE;

-- 50-51: admin_set_user_role
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222206', true);
SELECT set_config('request.jwt.claims', '{"sub":"22222222-2222-2222-2222-222222222206","role":"authenticated"}', true);

SELECT is(
  (SELECT role FROM public.admin_set_user_role(
    '22222222-2222-2222-2222-222222222203',
    'vendor',
    (SELECT id FROM public.vendors WHERE slug = 'test-bistro-b')
  )),
  'vendor',
  'admin_set_user_role updates target profiles.role to vendor'
);

RESET ROLE;

SELECT is(
  (SELECT count(*)::int
   FROM public.vendor_staff AS vs
   JOIN public.vendors AS v ON v.id = vs.vendor_id
   WHERE v.slug = 'test-bistro-b'
     AND vs.user_id = '22222222-2222-2222-2222-222222222203'),
  1,
  'admin_set_user_role with vendor_id links user in vendor_staff if missing'
);

SELECT * FROM finish();
ROLLBACK;
