BEGIN;

SELECT plan(97);

-- =============================================================================
-- 1-16: Schema objects, buckets, and RPC signatures exist
-- =============================================================================
SELECT has_table('public', 'rider_cash_ledger', 'rider_cash_ledger table exists');
SELECT has_table('public', 'vendor_payout_ledger', 'vendor_payout_ledger table exists');
SELECT has_table('public', 'rider_payout_ledger', 'rider_payout_ledger table exists');

SELECT results_eq(
  $$SELECT id, public FROM storage.buckets WHERE id IN ('public-assets', 'delivery-proofs') ORDER BY id$$,
  $$VALUES ('delivery-proofs'::text, false), ('public-assets'::text, true)$$,
  'storage buckets delivery-proofs (private) and public-assets (public) exist'
);

SELECT has_function('public', 'claim_delivery_job', ARRAY['bigint'], 'claim_delivery_job exists');
SELECT has_function('public', 'rider_unclaim_delivery', ARRAY['bigint', 'text'], 'rider_unclaim_delivery exists');
SELECT has_function('public', 'rider_mark_picked_up', ARRAY['bigint'], 'rider_mark_picked_up exists');
SELECT has_function('public', 'confirm_delivery', ARRAY['bigint', 'text', 'text'], 'confirm_delivery exists');
SELECT has_function('public', 'admin_assign_rider', ARRAY['bigint', 'uuid', 'boolean'], 'admin_assign_rider exists');
SELECT has_function('public', 'admin_cancel_order', ARRAY['bigint', 'text'], 'admin_cancel_order exists');
SELECT has_function('public', 'admin_confirm_delivery', ARRAY['bigint', 'text'], 'admin_confirm_delivery exists');
SELECT has_function('public', 'admin_mark_order_refunded', ARRAY['bigint', 'text'], 'admin_mark_order_refunded exists');
SELECT has_function('public', 'admin_record_cash_remittance', ARRAY['uuid', 'integer', 'text'], 'admin_record_cash_remittance exists');
SELECT has_function('public', 'admin_record_vendor_payout', ARRAY['bigint', 'integer', 'text'], 'admin_record_vendor_payout exists');
SELECT has_function('public', 'admin_record_rider_payout', ARRAY['uuid', 'integer', 'text'], 'admin_record_rider_payout exists');

SELECT is(
  (SELECT count(*)::int FROM pg_tables WHERE schemaname = 'public' AND tablename IN ('rider_cash_ledger', 'vendor_payout_ledger', 'rider_payout_ledger') AND rowsecurity = true),
  3,
  'RLS is enabled on all 3 ledger tables'
);

-- =============================================================================
-- Seed-safe fixtures inside transaction
-- =============================================================================
INSERT INTO public.campus_locations (zone_id, name, location_type, landmark_notes, is_active, sort_order)
SELECT dz.id, 'Test Dispatch Hostel OnCampus', 'hostel', 'Near central quad', true, 1
FROM public.delivery_zones AS dz
WHERE dz.code = 'on_campus';

INSERT INTO auth.users (
  id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at
) VALUES
(
  '55555555-5555-5555-5555-555555555501',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_disp_cust1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Cust One","phone":"0245000001"}'::jsonb, now(), now()
),
(
  '55555555-5555-5555-5555-555555555502',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_disp_cust2@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Cust Two","phone":"0245000002"}'::jsonb, now(), now()
),
(
  '55555555-5555-5555-5555-555555555503',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_disp_vendor1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Vendor One","phone":"0245000003"}'::jsonb, now(), now()
),
(
  '55555555-5555-5555-5555-555555555504',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_disp_vendor2@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Vendor Two","phone":"0245000004"}'::jsonb, now(), now()
),
(
  '55555555-5555-5555-5555-555555555505',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_disp_rider1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Rider One","phone":"0245000005"}'::jsonb, now(), now()
),
(
  '55555555-5555-5555-5555-555555555506',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_disp_rider2@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Rider Two","phone":"0245000006"}'::jsonb, now(), now()
),
(
  '55555555-5555-5555-5555-555555555507',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_disp_rider3_offline@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Rider Three","phone":"0245000007"}'::jsonb, now(), now()
),
(
  '55555555-5555-5555-5555-555555555508',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_disp_admin@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Dispatch Admin","phone":"0245000008"}'::jsonb, now(), now()
);

UPDATE public.profiles SET role = 'admin' WHERE id = '55555555-5555-5555-5555-555555555508';
UPDATE public.profiles SET role = 'rider' WHERE id IN (
  '55555555-5555-5555-5555-555555555505',
  '55555555-5555-5555-5555-555555555506',
  '55555555-5555-5555-5555-555555555507'
);
UPDATE public.profiles SET role = 'vendor' WHERE id IN (
  '55555555-5555-5555-5555-555555555503',
  '55555555-5555-5555-5555-555555555504'
);

INSERT INTO public.rider_profiles (user_id, vehicle_type, plate_number, approval_status, is_approved, is_online, cash_on_hand_pesewas)
VALUES
  ('55555555-5555-5555-5555-555555555505', 'motorbike', 'GR-5001-26', 'approved', true, true, 0),
  ('55555555-5555-5555-5555-555555555506', 'motorbike', 'GR-5002-26', 'approved', true, true, 0),
  ('55555555-5555-5555-5555-555555555507', 'bicycle', NULL, 'approved', true, false, 0);

INSERT INTO public.vendors (name, slug, campus_location_id, min_order_pesewas, approval_status, is_active, is_open)
VALUES
  ('Test Dispatch Kitchen 1', 'test-dispatch-vendor-1', (SELECT id FROM public.campus_locations WHERE name = 'Test Dispatch Hostel OnCampus'), 0, 'approved', true, true),
  ('Test Dispatch Kitchen 2', 'test-dispatch-vendor-2', (SELECT id FROM public.campus_locations WHERE name = 'Test Dispatch Hostel OnCampus'), 0, 'approved', true, true);

INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
VALUES
  ((SELECT id FROM public.vendors WHERE slug = 'test-dispatch-vendor-1'), '55555555-5555-5555-5555-555555555503', 'owner'),
  ((SELECT id FROM public.vendors WHERE slug = 'test-dispatch-vendor-2'), '55555555-5555-5555-5555-555555555504', 'owner');

INSERT INTO public.menu_items (vendor_id, name, price_pesewas, is_available)
VALUES
  ((SELECT id FROM public.vendors WHERE slug = 'test-dispatch-vendor-1'), 'Test Dispatch Waakye', 4000, true),
  ((SELECT id FROM public.vendors WHERE slug = 'test-dispatch-vendor-2'), 'Test Dispatch Banku', 5000, true);

SELECT set_config('test.loc_id', (SELECT id::text FROM public.campus_locations WHERE name = 'Test Dispatch Hostel OnCampus'), true);
SELECT set_config('test.v1_id', (SELECT id::text FROM public.vendors WHERE slug = 'test-dispatch-vendor-1'), true);
SELECT set_config('test.v2_id', (SELECT id::text FROM public.vendors WHERE slug = 'test-dispatch-vendor-2'), true);
SELECT set_config('test.item1_id', (SELECT id::text FROM public.menu_items WHERE name = 'Test Dispatch Waakye'), true);
SELECT set_config('test.item2_id', (SELECT id::text FROM public.menu_items WHERE name = 'Test Dispatch Banku'), true);

-- Create orders as Cust 1:
-- 1) ord_cod_1: delivery COD (total = 4000 + 500 + 200 = 4700, vendor_net = 3400, rider_payout = 400)
-- 2) ord_cod_2: delivery COD (for active-job cap & COD cash limit)
-- 3) ord_momo_1: delivery MoMo (paid)
-- 4) ord_pickup_1: pickup COD
-- 5) ord_lockout: delivery COD (for 5x wrong PIN lockout + admin_confirm_delivery)
-- 6) ord_refund: delivery MoMo (paid, cancelled by admin -> refund_pending -> refunded)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555501', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555501","role":"authenticated"}', true);

SELECT set_config('test.ord_cod_1_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'cod', current_setting('test.loc_id')::bigint, 'Room 1', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_cod_2_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'cod', current_setting('test.loc_id')::bigint, 'Room 2', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_momo_1_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'momo', current_setting('test.loc_id')::bigint, 'Room 3', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_pickup_1_id', ((SELECT public.create_order(
  current_setting('test.v2_id')::bigint, 'pickup', 'cod', NULL, NULL, NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item2_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_lockout_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'cod', current_setting('test.loc_id')::bigint, 'Room 4', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_refund_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'momo', current_setting('test.loc_id')::bigint, 'Room 5', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

RESET ROLE;

-- Confirm MoMo payments as service_role
INSERT INTO public.payments (order_id, customer_id, reference, amount_pesewas, status)
VALUES
  (current_setting('test.ord_momo_1_id')::bigint, '55555555-5555-5555-5555-555555555501', 'CHOW-DISP-MOMO-1', 4700, 'initialized'),
  (current_setting('test.ord_refund_id')::bigint, '55555555-5555-5555-5555-555555555501', 'CHOW-DISP-MOMO-2', 4700, 'initialized');

SET LOCAL ROLE service_role;
SELECT public.internal_confirm_momo_payment('CHOW-DISP-MOMO-1', '{}'::jsonb);
SELECT public.internal_confirm_momo_payment('CHOW-DISP-MOMO-2', '{}'::jsonb);
RESET ROLE;

-- Advance Vendor 1 orders to preparing / ready_for_pickup
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555503', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555503","role":"authenticated"}', true);

SELECT public.vendor_respond_order(current_setting('test.ord_cod_1_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_cod_1_id')::bigint, 'preparing');

SELECT public.vendor_respond_order(current_setting('test.ord_cod_2_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_cod_2_id')::bigint, 'preparing');
SELECT public.vendor_update_order_status(current_setting('test.ord_cod_2_id')::bigint, 'ready_for_pickup');

SELECT public.vendor_respond_order(current_setting('test.ord_momo_1_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_momo_1_id')::bigint, 'preparing');
SELECT public.vendor_update_order_status(current_setting('test.ord_momo_1_id')::bigint, 'ready_for_pickup');

SELECT public.vendor_respond_order(current_setting('test.ord_lockout_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_lockout_id')::bigint, 'preparing');
SELECT public.vendor_update_order_status(current_setting('test.ord_lockout_id')::bigint, 'ready_for_pickup');

SELECT public.vendor_respond_order(current_setting('test.ord_refund_id')::bigint, true, NULL);

RESET ROLE;

-- Advance Vendor 2 pickup order to ready_for_pickup
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555504', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555504","role":"authenticated"}', true);

SELECT public.vendor_respond_order(current_setting('test.ord_pickup_1_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_pickup_1_id')::bigint, 'preparing');
SELECT public.vendor_update_order_status(current_setting('test.ord_pickup_1_id')::bigint, 'ready_for_pickup');

RESET ROLE;

-- Save delivery codes in transaction GUCs as postgres (never exposed to riders/vendors)
SELECT set_config('test.pin_cod_1', (SELECT delivery_code FROM public.order_secrets WHERE order_id = current_setting('test.ord_cod_1_id')::bigint), true);
SELECT set_config('test.pin_cod_2', (SELECT delivery_code FROM public.order_secrets WHERE order_id = current_setting('test.ord_cod_2_id')::bigint), true);
SELECT set_config('test.pin_momo_1', (SELECT delivery_code FROM public.order_secrets WHERE order_id = current_setting('test.ord_momo_1_id')::bigint), true);
SELECT set_config('test.pin_pickup_1', (SELECT delivery_code FROM public.order_secrets WHERE order_id = current_setting('test.ord_pickup_1_id')::bigint), true);
SELECT set_config('test.pin_lockout', (SELECT delivery_code FROM public.order_secrets WHERE order_id = current_setting('test.ord_lockout_id')::bigint), true);

-- =============================================================================
-- 17-29: Atomic claim, active-job cap, unclaim, pickup, and COD cash limit
-- =============================================================================
-- Offline Rider 3 cannot claim
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555507', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555507","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.claim_delivery_job(current_setting('test.ord_cod_1_id')::bigint)$$,
  '42501', NULL, 'offline rider cannot claim delivery job'
);
RESET ROLE;

-- Online Rider 1 claims ord_cod_1 in preparing; blocked from claiming pickup or second active job
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);

SELECT is(
  (SELECT rider_id FROM public.claim_delivery_job(current_setting('test.ord_cod_1_id')::bigint)),
  '55555555-5555-5555-5555-555555555505'::uuid,
  'online approved rider can claim delivery job in preparing'
);

SELECT throws_ok(
  $$SELECT public.claim_delivery_job(current_setting('test.ord_cod_2_id')::bigint)$$,
  '22023', NULL, 'rider holding an active job cannot claim a second job (active-job cap)'
);

SELECT throws_ok(
  $$SELECT public.rider_mark_picked_up(current_setting('test.ord_cod_1_id')::bigint)$$,
  '22023', NULL, 'rider_mark_picked_up fails while order is still preparing'
);

RESET ROLE;

-- Rider 2 cannot claim already-claimed ord_cod_1, nor claim a pickup order
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555506', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555506","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.claim_delivery_job(current_setting('test.ord_cod_1_id')::bigint)$$,
  '22023', NULL, 'second rider cannot claim an already-claimed order'
);

SELECT throws_ok(
  $$SELECT public.claim_delivery_job(current_setting('test.ord_pickup_1_id')::bigint)$$,
  '22023', NULL, 'rider cannot claim a pickup order'
);

RESET ROLE;

-- Vendor 1 moves ord_cod_1 to ready_for_pickup; Rider 1 unclaims in ready_for_pickup -> rider_id = NULL
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555503', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555503","role":"authenticated"}', true);
SELECT public.vendor_update_order_status(current_setting('test.ord_cod_1_id')::bigint, 'ready_for_pickup');
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);

SELECT is(
  (SELECT rider_id FROM public.rider_unclaim_delivery(current_setting('test.ord_cod_1_id')::bigint, 'Flat tire')),
  NULL::uuid,
  'rider_unclaim_delivery releases rider_id=NULL in ready_for_pickup'
);

RESET ROLE;

-- Rider 2 claims ord_cod_1 in ready_for_pickup, marks picked_up, and then unclaim fails
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555506', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555506","role":"authenticated"}', true);

SELECT is(
  (SELECT rider_id FROM public.claim_delivery_job(current_setting('test.ord_cod_1_id')::bigint)),
  '55555555-5555-5555-5555-555555555506'::uuid,
  'another rider can claim unclaimed job in ready_for_pickup'
);

SELECT is(
  (SELECT status FROM public.rider_mark_picked_up(current_setting('test.ord_cod_1_id')::bigint)),
  'picked_up',
  'rider_mark_picked_up transitions ready_for_pickup to picked_up'
);

SELECT throws_ok(
  $$SELECT public.rider_unclaim_delivery(current_setting('test.ord_cod_1_id')::bigint, 'Too late')$$,
  '22023', NULL, 'rider_unclaim_delivery fails once order is picked_up'
);

RESET ROLE;

-- COD cash limit: Rider 1 with cash_on_hand_pesewas = 30000 is blocked from COD, allowed on paid MoMo
UPDATE public.rider_profiles
SET cash_on_hand_pesewas = 30000
WHERE user_id = '55555555-5555-5555-5555-555555555505';

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.claim_delivery_job(current_setting('test.ord_cod_2_id')::bigint)$$,
  '22023', NULL, 'rider at rider_cash_limit_pesewas (30000) is blocked from claiming COD job'
);

SELECT is(
  (SELECT rider_id FROM public.claim_delivery_job(current_setting('test.ord_momo_1_id')::bigint)),
  '55555555-5555-5555-5555-555555555505'::uuid,
  'rider at cash limit can still claim a paid MoMo job'
);

-- Unclaim ord_momo_1 so Rider 1 is free for later admin_assign_rider tests
SELECT public.rider_unclaim_delivery(current_setting('test.ord_momo_1_id')::bigint, 'Reset for test');
RESET ROLE;

UPDATE public.rider_profiles
SET cash_on_hand_pesewas = 0
WHERE user_id = '55555555-5555-5555-5555-555555555505';

-- =============================================================================
-- 30-43: Storage RLS (delivery-proofs and public-assets)
-- =============================================================================
-- Unassigned Rider 1 cannot upload proof for ord_cod_1 (assigned to Rider 2)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('delivery-proofs', current_setting('test.ord_cod_1_id') || '/forged.jpg', '55555555-5555-5555-5555-555555555505'::uuid, '55555555-5555-5555-5555-555555555505')$$,
  '42501', NULL, 'unassigned rider cannot insert into delivery-proofs'
);
RESET ROLE;

-- Customer 1 cannot upload proof into delivery-proofs
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555501', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555501","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('delivery-proofs', current_setting('test.ord_cod_1_id') || '/cust.jpg', '55555555-5555-5555-5555-555555555501'::uuid, '55555555-5555-5555-5555-555555555501')$$,
  '42501', NULL, 'customer cannot insert into delivery-proofs'
);
RESET ROLE;

-- Assigned Rider 2 cannot upload proof for ord_cod_2 before claiming/picking up (not picked_up)
-- Also test Rider 2 CAN INSERT, SELECT, UPDATE on ord_cod_1 (which IS picked_up and assigned to Rider 2)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555506', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555506","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('delivery-proofs', current_setting('test.ord_cod_2_id') || '/early.jpg', '55555555-5555-5555-5555-555555555506'::uuid, '55555555-5555-5555-5555-555555555506')$$,
  '42501', NULL, 'rider cannot insert into delivery-proofs for non-picked_up order'
);

SELECT lives_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('delivery-proofs', current_setting('test.ord_cod_1_id') || '/proof1.jpg', '55555555-5555-5555-5555-555555555506'::uuid, '55555555-5555-5555-5555-555555555506')$$,
  'assigned rider can INSERT into delivery-proofs under <order_id>/ when picked_up'
);

SELECT is(
  (SELECT count(*)::int FROM storage.objects WHERE bucket_id = 'delivery-proofs' AND name = current_setting('test.ord_cod_1_id') || '/proof1.jpg'),
  1,
  'assigned rider can SELECT own uploaded proof while picked_up'
);

SELECT lives_ok(
  $$UPDATE storage.objects
    SET metadata = '{"updated":true}'::jsonb
    WHERE bucket_id = 'delivery-proofs' AND name = current_setting('test.ord_cod_1_id') || '/proof1.jpg'$$,
  'assigned rider can UPDATE own proof in delivery-proofs while picked_up'
);
RESET ROLE;

-- Customer 1 (owner of ord_cod_1) can SELECT proof; Customer 2 gets 0 rows; Admin can SELECT
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555501', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555501","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM storage.objects WHERE bucket_id = 'delivery-proofs' AND name = current_setting('test.ord_cod_1_id') || '/proof1.jpg'),
  1,
  'order customer can SELECT delivery proof'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555502', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555502","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM storage.objects WHERE bucket_id = 'delivery-proofs' AND name = current_setting('test.ord_cod_1_id') || '/proof1.jpg'),
  0,
  'unrelated customer cannot SELECT another customer delivery proof'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555508', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555508","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM storage.objects WHERE bucket_id = 'delivery-proofs' AND name = current_setting('test.ord_cod_1_id') || '/proof1.jpg'),
  1,
  'admin can SELECT delivery proof'
);
RESET ROLE;

-- public-assets: vendor scoped to vendors/<vendor_id>/..., user scoped to avatars/<uid>/..., anon can SELECT
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555503', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555503","role":"authenticated"}', true);

SELECT lives_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('public-assets', 'vendors/' || current_setting('test.v1_id') || '/logo.png', '55555555-5555-5555-5555-555555555503'::uuid, '55555555-5555-5555-5555-555555555503')$$,
  'vendor staff can upload under vendors/<own_vendor_id>/ in public-assets'
);

SELECT throws_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('public-assets', 'vendors/' || current_setting('test.v2_id') || '/hijack.png', '55555555-5555-5555-5555-555555555503'::uuid, '55555555-5555-5555-5555-555555555503')$$,
  '42501', NULL, 'vendor staff cannot upload under another vendor prefix in public-assets'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555501', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555501","role":"authenticated"}', true);

SELECT lives_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('public-assets', 'avatars/55555555-5555-5555-5555-555555555501/me.png', '55555555-5555-5555-5555-555555555501'::uuid, '55555555-5555-5555-5555-555555555501')$$,
  'user can upload own avatar under avatars/<uid>/ in public-assets'
);

SELECT throws_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('public-assets', 'avatars/55555555-5555-5555-5555-555555555502/other.png', '55555555-5555-5555-5555-555555555501'::uuid, '55555555-5555-5555-5555-555555555501')$$,
  '42501', NULL, 'user cannot upload under another user avatar prefix in public-assets'
);
RESET ROLE;

SET LOCAL ROLE anon;
SELECT is(
  (SELECT count(*)::int FROM storage.objects WHERE bucket_id = 'public-assets' AND name = 'vendors/' || current_setting('test.v1_id') || '/logo.png'),
  1,
  'anon can SELECT public-assets'
);
RESET ROLE;

-- =============================================================================
-- 44-59: Dual Confirmation & Review Focus #4 (Proof validation, PIN lockout, Ledgers)
-- =============================================================================
-- Fixture: insert a forged storage.objects row under <ord_cod_1_id>/stolen.jpg owned by Rider 1 (NOT Rider 2)
INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
VALUES (
  'delivery-proofs',
  current_setting('test.ord_cod_1_id') || '/stolen.jpg',
  '55555555-5555-5555-5555-555555555505'::uuid,
  '55555555-5555-5555-5555-555555555505'
);

-- Also insert a valid proof owned by Rider 2 under <ord_cod_2_id>/wrong_order.jpg
INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
VALUES (
  'delivery-proofs',
  current_setting('test.ord_cod_2_id') || '/wrong_order.jpg',
  '55555555-5555-5555-5555-555555555506'::uuid,
  '55555555-5555-5555-5555-555555555506'
);

-- Unassigned Rider 1 cannot confirm ord_cod_1
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.confirm_delivery(current_setting('test.ord_cod_1_id')::bigint, current_setting('test.pin_cod_1'), current_setting('test.ord_cod_1_id') || '/stolen.jpg')$$,
  '42501', NULL, 'unassigned rider cannot call confirm_delivery'
);
RESET ROLE;

-- Assigned Rider 2 tests Review Focus #4 proof rejections + valid delivery confirmation
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555506', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555506","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.confirm_delivery(current_setting('test.ord_cod_1_id')::bigint, current_setting('test.pin_cod_1'), NULL)$$,
  '22023', NULL, 'confirm_delivery on delivery rejects NULL p_photo_path'
);

SELECT throws_ok(
  $$SELECT public.confirm_delivery(current_setting('test.ord_cod_1_id')::bigint, current_setting('test.pin_cod_1'), current_setting('test.ord_cod_2_id') || '/wrong_order.jpg')$$,
  '22023', NULL, 'Review Focus #4: confirm_delivery rejects photo path outside <order_id>/%'
);

SELECT throws_ok(
  $$SELECT public.confirm_delivery(current_setting('test.ord_cod_1_id')::bigint, current_setting('test.pin_cod_1'), current_setting('test.ord_cod_1_id') || '/nonexistent.jpg')$$,
  '22023', NULL, 'confirm_delivery rejects non-existent storage proof path'
);

SELECT throws_ok(
  $$SELECT public.confirm_delivery(current_setting('test.ord_cod_1_id')::bigint, current_setting('test.pin_cod_1'), current_setting('test.ord_cod_1_id') || '/stolen.jpg')$$,
  '42501', NULL, 'Review Focus #4: confirm_delivery rejects storage.objects proof owned by another user'
);

-- Wrong PIN test on ord_cod_1 (1 attempt; leaves status = picked_up, increments failed_attempts)
SELECT set_config(
  'test.wrong_pin_1',
  CASE WHEN current_setting('test.pin_cod_1') = '0000' THEN '9999' ELSE '0000' END,
  true
);

SELECT is(
  (SELECT status FROM public.confirm_delivery(current_setting('test.ord_cod_1_id')::bigint, current_setting('test.wrong_pin_1'), current_setting('test.ord_cod_1_id') || '/proof1.jpg')),
  'picked_up',
  'confirm_delivery rejects wrong PIN and leaves order in picked_up'
);

-- Now valid PIN + valid owned proof on COD delivery order
SELECT results_eq(
  $$SELECT status, payment_status, delivery_photo_path
    FROM public.confirm_delivery(
      current_setting('test.ord_cod_1_id')::bigint,
      current_setting('test.pin_cod_1'),
      current_setting('test.ord_cod_1_id') || '/proof1.jpg'
    )$$,
  $$SELECT 'delivered'::text, 'paid'::text, (current_setting('test.ord_cod_1_id') || '/proof1.jpg')::text$$,
  'confirm_delivery with valid proof and PIN transitions COD delivery order to delivered and paid'
);

RESET ROLE;

SELECT is(
  (SELECT failed_attempts::int FROM public.order_secrets WHERE order_id = current_setting('test.ord_cod_1_id')::bigint),
  1,
  'failed_attempts persisted at 1 before successful verification'
);

SELECT ok(
  (SELECT verified_at IS NOT NULL FROM public.order_secrets WHERE order_id = current_setting('test.ord_cod_1_id')::bigint),
  'confirm_delivery sets order_secrets.verified_at'
);

SELECT results_eq(
  $$SELECT entry_type, amount_pesewas FROM public.vendor_payout_ledger WHERE order_id = current_setting('test.ord_cod_1_id')::bigint$$,
  $$VALUES ('order_earning'::text, 3400)$$,
  'confirm_delivery credits +vendor_net_pesewas to vendor_payout_ledger'
);

SELECT results_eq(
  $$SELECT rider_id, entry_type, amount_pesewas FROM public.rider_payout_ledger WHERE order_id = current_setting('test.ord_cod_1_id')::bigint$$,
  $$VALUES ('55555555-5555-5555-5555-555555555506'::uuid, 'delivery_earning'::text, 400)$$,
  'confirm_delivery credits +rider_payout_pesewas to rider_payout_ledger'
);

SELECT results_eq(
  $$SELECT rider_id, entry_type, amount_pesewas FROM public.rider_cash_ledger WHERE order_id = current_setting('test.ord_cod_1_id')::bigint$$,
  $$VALUES ('55555555-5555-5555-5555-555555555506'::uuid, 'cod_collected'::text, 4700)$$,
  'confirm_delivery on COD posts +total_pesewas cod_collected to rider_cash_ledger'
);

SELECT is(
  (SELECT cash_on_hand_pesewas FROM public.rider_profiles WHERE user_id = '55555555-5555-5555-5555-555555555506'),
  4700,
  'confirm_delivery on COD increments rider_profiles.cash_on_hand_pesewas by total_pesewas'
);

-- Pickup order confirmation by Vendor 2 staff (PIN only, p_photo_path IS NULL, no rider ledger rows)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555503', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555503","role":"authenticated"}', true);
SELECT throws_ok(
  $$SELECT public.confirm_delivery(current_setting('test.ord_pickup_1_id')::bigint, current_setting('test.pin_pickup_1'), NULL)$$,
  '42501', NULL, 'other vendor staff cannot confirm pickup order'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555504', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555504","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT status, payment_status, delivery_photo_path
    FROM public.confirm_delivery(current_setting('test.ord_pickup_1_id')::bigint, current_setting('test.pin_pickup_1'), NULL)$$,
  $$VALUES ('delivered'::text, 'paid'::text, NULL::text)$$,
  'confirm_delivery on pickup by vendor staff succeeds with PIN only and p_photo_path=NULL'
);
RESET ROLE;

SELECT results_eq(
  $$SELECT entry_type, amount_pesewas FROM public.vendor_payout_ledger WHERE order_id = current_setting('test.ord_pickup_1_id')::bigint$$,
  $$VALUES ('order_earning'::text, 4250)$$,
  'pickup confirm_delivery credits vendor_payout_ledger (+4250)'
);

SELECT is(
  (SELECT count(*)::int FROM public.rider_payout_ledger WHERE order_id = current_setting('test.ord_pickup_1_id')::bigint)
  + (SELECT count(*)::int FROM public.rider_cash_ledger WHERE order_id = current_setting('test.ord_pickup_1_id')::bigint),
  0,
  'pickup confirm_delivery writes zero rider_payout_ledger or rider_cash_ledger rows'
);

-- =============================================================================
-- 60-66: 5-attempt PIN lockout & admin_confirm_delivery resolution
-- =============================================================================
-- Rider 2 (now free!) claims ord_lockout_id, marks picked_up, uploads proof, fails PIN 5 times
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555506', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555506","role":"authenticated"}', true);

SELECT public.claim_delivery_job(current_setting('test.ord_lockout_id')::bigint);
SELECT public.rider_mark_picked_up(current_setting('test.ord_lockout_id')::bigint);

INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
VALUES ('delivery-proofs', current_setting('test.ord_lockout_id') || '/lockproof.jpg', '55555555-5555-5555-5555-555555555506'::uuid, '55555555-5555-5555-5555-555555555506');

SELECT set_config(
  'test.wrong_pin_lock',
  CASE WHEN current_setting('test.pin_lockout') = '0000' THEN '9999' ELSE '0000' END,
  true
);

SELECT public.confirm_delivery(current_setting('test.ord_lockout_id')::bigint, current_setting('test.wrong_pin_lock'), current_setting('test.ord_lockout_id') || '/lockproof.jpg');
SELECT public.confirm_delivery(current_setting('test.ord_lockout_id')::bigint, current_setting('test.wrong_pin_lock'), current_setting('test.ord_lockout_id') || '/lockproof.jpg');
SELECT public.confirm_delivery(current_setting('test.ord_lockout_id')::bigint, current_setting('test.wrong_pin_lock'), current_setting('test.ord_lockout_id') || '/lockproof.jpg');
SELECT public.confirm_delivery(current_setting('test.ord_lockout_id')::bigint, current_setting('test.wrong_pin_lock'), current_setting('test.ord_lockout_id') || '/lockproof.jpg');
SELECT public.confirm_delivery(current_setting('test.ord_lockout_id')::bigint, current_setting('test.wrong_pin_lock'), current_setting('test.ord_lockout_id') || '/lockproof.jpg');

SELECT throws_ok(
  $$SELECT public.confirm_delivery(
      current_setting('test.ord_lockout_id')::bigint,
      current_setting('test.pin_lockout'),
      current_setting('test.ord_lockout_id') || '/lockproof.jpg'
    )$$,
  '42501', NULL, 'confirm_delivery rejects even the correct PIN once order_secrets.locked_at is set'
);

-- Non-admin cannot call admin_confirm_delivery
SELECT throws_ok(
  $$SELECT public.admin_confirm_delivery(current_setting('test.ord_lockout_id')::bigint, 'Rider bypass attempt')$$,
  '42501', NULL, 'non-admin cannot call admin_confirm_delivery'
);
RESET ROLE;

SELECT results_eq(
  $$SELECT failed_attempts::int, (locked_at IS NOT NULL) FROM public.order_secrets WHERE order_id = current_setting('test.ord_lockout_id')::bigint$$,
  $$VALUES (5, true)$$,
  '5th wrong PIN sets failed_attempts=5 and locked_at NOT NULL'
);

-- Admin resolves lockout via admin_confirm_delivery
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555508', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555508","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT status, payment_status FROM public.admin_confirm_delivery(current_setting('test.ord_lockout_id')::bigint, 'Customer verified over phone')$$,
  $$VALUES ('delivered'::text, 'paid'::text)$$,
  'admin_confirm_delivery resolves lockout and marks order delivered/paid'
);
RESET ROLE;

SELECT ok(
  (SELECT verified_at IS NOT NULL FROM public.order_secrets WHERE order_id = current_setting('test.ord_lockout_id')::bigint),
  'admin_confirm_delivery sets order_secrets.verified_at'
);

SELECT is(
  (SELECT cash_on_hand_pesewas FROM public.rider_profiles WHERE user_id = '55555555-5555-5555-5555-555555555506'),
  9400,
  'admin_confirm_delivery on COD credits ledgers and increments rider cash_on_hand_pesewas (4700 + 4700 = 9400)'
);

-- =============================================================================
-- 67-82: Admin Remittances, Payouts, Assign/Unassign, Cancel & Refund RPCs
-- =============================================================================
-- Non-admin blocked on admin RPCs
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.admin_record_cash_remittance('55555555-5555-5555-5555-555555555506'::uuid, 1000, 'Spoof')$$,
  '42501', NULL, 'non-admin cannot call admin_record_cash_remittance'
);
SELECT throws_ok(
  $$SELECT public.admin_assign_rider(current_setting('test.ord_momo_1_id')::bigint, '55555555-5555-5555-5555-555555555505'::uuid, false)$$,
  '42501', NULL, 'non-admin cannot call admin_assign_rider'
);
RESET ROLE;

-- Admin remittances & payouts (Review Focus #4)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555508', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555508","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.admin_record_cash_remittance('55555555-5555-5555-5555-555555555506'::uuid, 0, 'Zero')$$,
  '22023', NULL, 'admin_record_cash_remittance rejects p_amount_pesewas <= 0'
);

SELECT throws_ok(
  $$SELECT public.admin_record_cash_remittance('55555555-5555-5555-5555-555555555506'::uuid, -500, 'Negative')$$,
  '22023', NULL, 'admin_record_cash_remittance rejects negative p_amount_pesewas'
);

SELECT throws_ok(
  $$SELECT public.admin_record_cash_remittance('55555555-5555-5555-5555-555555555506'::uuid, 9401, 'Over cash on hand')$$,
  '22023', NULL, 'Review Focus #4: admin_record_cash_remittance rejects amount exceeding cash_on_hand_pesewas'
);

SELECT results_eq(
  $$SELECT entry_type, amount_pesewas FROM public.admin_record_cash_remittance('55555555-5555-5555-5555-555555555506'::uuid, 5000, 'Partial remittance')$$,
  $$VALUES ('cash_remitted'::text, -5000)$$,
  'admin_record_cash_remittance records negative cash_remitted ledger row'
);

SELECT is(
  (SELECT cash_on_hand_pesewas FROM public.rider_profiles WHERE user_id = '55555555-5555-5555-5555-555555555506'),
  4400,
  'admin_record_cash_remittance decrements rider_profiles.cash_on_hand_pesewas (9400 - 5000 = 4400)'
);

SELECT results_eq(
  $$SELECT entry_type, amount_pesewas FROM public.admin_record_vendor_payout(current_setting('test.v1_id')::bigint, 6800, 'Weekly MoMo settlement')$$,
  $$VALUES ('payout_settled'::text, -6800)$$,
  'admin_record_vendor_payout inserts negative payout_settled row'
);

SELECT results_eq(
  $$SELECT entry_type, amount_pesewas FROM public.admin_record_rider_payout('55555555-5555-5555-5555-555555555506'::uuid, 800, 'Rider payout')$$,
  $$VALUES ('payout_settled'::text, -800)$$,
  'admin_record_rider_payout inserts negative payout_settled row'
);

-- Admin assign / unassign / force override
SELECT is(
  (SELECT rider_id FROM public.admin_assign_rider(current_setting('test.ord_momo_1_id')::bigint, '55555555-5555-5555-5555-555555555505'::uuid, false)),
  '55555555-5555-5555-5555-555555555505'::uuid,
  'admin_assign_rider assigns rider to active delivery order'
);

-- Rider 1 already holds ord_momo_1 -> assigning ord_cod_2 with p_force=false fails, p_force=true succeeds
SELECT throws_ok(
  $$SELECT public.admin_assign_rider(current_setting('test.ord_cod_2_id')::bigint, '55555555-5555-5555-5555-555555555505'::uuid, false)$$,
  '22023', NULL, 'admin_assign_rider enforces active-job limit when p_force=false'
);

SELECT is(
  (SELECT rider_id FROM public.admin_assign_rider(current_setting('test.ord_cod_2_id')::bigint, '55555555-5555-5555-5555-555555555505'::uuid, true)),
  '55555555-5555-5555-5555-555555555505'::uuid,
  'admin_assign_rider overrides limits when p_force=true'
);

SELECT is(
  (SELECT rider_id FROM public.admin_assign_rider(current_setting('test.ord_cod_2_id')::bigint, NULL, false)),
  NULL::uuid,
  'admin_assign_rider(..., NULL) unassigns rider'
);

-- admin_cancel_order on paid MoMo ord_refund_id -> status=cancelled, payment_status=refund_pending
SELECT results_eq(
  $$SELECT status, payment_status FROM public.admin_cancel_order(current_setting('test.ord_refund_id')::bigint, 'Store closed unexpectedly')$$,
  $$VALUES ('cancelled'::text, 'refund_pending'::text)$$,
  'admin_cancel_order cancels paid MoMo order and sets payment_status=refund_pending'
);

-- admin_mark_order_refunded moves refund_pending -> refunded, and rejects non-refund_pending
SELECT results_eq(
  $$SELECT payment_status FROM public.admin_mark_order_refunded(current_setting('test.ord_refund_id')::bigint, 'PAYSTACK-REFUND-001')$$,
  $$VALUES ('refunded'::text)$$,
  'admin_mark_order_refunded transitions refund_pending to refunded'
);

SELECT throws_ok(
  $$SELECT public.admin_mark_order_refunded(current_setting('test.ord_cod_2_id')::bigint, 'INVALID-REFUND')$$,
  '22023', NULL, 'admin_mark_order_refunded rejects order not in refund_pending'
);

RESET ROLE;

-- =============================================================================
-- 83-92: Ledger RLS isolation & direct write blocking
-- =============================================================================
-- Rider 2 sees own rider_cash_ledger & rider_payout_ledger rows, not Rider 1's (if any)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555506', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555506","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.rider_cash_ledger WHERE order_id IN (current_setting('test.ord_cod_1_id')::bigint, current_setting('test.ord_lockout_id')::bigint)),
  2,
  'rider can SELECT own rider_cash_ledger rows'
);

SELECT is(
  (SELECT count(*)::int FROM public.vendor_payout_ledger WHERE vendor_id IN (current_setting('test.v1_id')::bigint, current_setting('test.v2_id')::bigint)),
  0,
  'rider gets 0 rows on vendor_payout_ledger'
);

-- Direct client writes blocked on all 3 ledger tables
SELECT throws_ok(
  $$INSERT INTO public.rider_cash_ledger (rider_id, entry_type, amount_pesewas) VALUES ('55555555-5555-5555-5555-555555555506', 'cash_remitted', -100)$$,
  '42501', NULL, 'direct INSERT on rider_cash_ledger is blocked'
);
SELECT throws_ok(
  $$UPDATE public.rider_cash_ledger SET amount_pesewas = 0 WHERE rider_id = '55555555-5555-5555-5555-555555555506'$$,
  '42501', NULL, 'direct UPDATE on rider_cash_ledger is blocked'
);
SELECT throws_ok(
  $$INSERT INTO public.vendor_payout_ledger (vendor_id, entry_type, amount_pesewas) VALUES (current_setting('test.v1_id')::bigint, 'order_earning', 1000)$$,
  '42501', NULL, 'direct INSERT on vendor_payout_ledger is blocked'
);
SELECT throws_ok(
  $$DELETE FROM public.vendor_payout_ledger WHERE vendor_id = current_setting('test.v1_id')::bigint$$,
  '42501', NULL, 'direct DELETE on vendor_payout_ledger is blocked'
);
SELECT throws_ok(
  $$INSERT INTO public.rider_payout_ledger (rider_id, entry_type, amount_pesewas) VALUES ('55555555-5555-5555-5555-555555555506', 'delivery_earning', 1000)$$,
  '42501', NULL, 'direct INSERT on rider_payout_ledger is blocked'
);
SELECT throws_ok(
  $$UPDATE public.rider_payout_ledger SET amount_pesewas = 9999 WHERE rider_id = '55555555-5555-5555-5555-555555555506'$$,
  '42501', NULL, 'direct UPDATE on rider_payout_ledger is blocked'
);

RESET ROLE;

-- Vendor 1 staff sees only Vendor 1's vendor_payout_ledger rows, not Vendor 2's
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555503', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555503","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT
      (SELECT count(*)::int FROM public.vendor_payout_ledger WHERE vendor_id = current_setting('test.v1_id')::bigint),
      (SELECT count(*)::int FROM public.vendor_payout_ledger WHERE vendor_id = current_setting('test.v2_id')::bigint)$$,
  $$VALUES (3, 0)$$,
  'vendor staff sees only own vendor_payout_ledger rows (2 earnings + 1 payout = 3; 0 for other vendor)'
);
RESET ROLE;

-- Rider 1 sees 0 rows of Rider 2's rider_payout_ledger
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.rider_payout_ledger WHERE rider_id = '55555555-5555-5555-5555-555555555506'),
  0,
  'rider cannot SELECT another rider payout ledger rows'
);
RESET ROLE;

-- =============================================================================
-- 92-98: Round 1 Regression Tests (Proof re-ownership & 'placed' active-job cap)
-- =============================================================================
-- Create fresh delivery order for reassignment proof test & 'placed' order for active-job cap
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555501', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555501","role":"authenticated"}', true);

SELECT set_config('test.ord_reassign_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'cod', current_setting('test.loc_id')::bigint, 'Room 6', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_placed_cap_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'cod', current_setting('test.loc_id')::bigint, 'Room 7', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);
RESET ROLE;

SELECT set_config('test.pin_reassign', (SELECT delivery_code FROM public.order_secrets WHERE order_id = current_setting('test.ord_reassign_id')::bigint), true);

-- Free Rider 1 from ord_momo_1_id so we can isolate 'placed' cap & reassignment cleanly
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555508', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555508","role":"authenticated"}', true);
SELECT public.admin_assign_rider(current_setting('test.ord_momo_1_id')::bigint, NULL, false);
RESET ROLE;

-- Move ord_reassign_id to ready_for_pickup, Rider 1 claims, picks up, uploads proof
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555503', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555503","role":"authenticated"}', true);
SELECT public.vendor_respond_order(current_setting('test.ord_reassign_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_reassign_id')::bigint, 'preparing');
SELECT public.vendor_update_order_status(current_setting('test.ord_reassign_id')::bigint, 'ready_for_pickup');
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);
SELECT public.claim_delivery_job(current_setting('test.ord_reassign_id')::bigint);
SELECT public.rider_mark_picked_up(current_setting('test.ord_reassign_id')::bigint);

SELECT throws_ok(
  $$INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
    VALUES ('delivery-proofs', current_setting('test.ord_reassign_id') || '/null_owner.jpg', NULL, NULL)$$,
  '42501', NULL, 'delivery-proofs INSERT rejects NULL owner/owner_id'
);

INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
VALUES ('delivery-proofs', current_setting('test.ord_reassign_id') || '/r1proof.jpg', '55555555-5555-5555-5555-555555555505'::uuid, '55555555-5555-5555-5555-555555555505');
RESET ROLE;

-- Admin reassigns picked_up order from Rider 1 to Rider 2
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555508', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555508","role":"authenticated"}', true);
SELECT public.admin_assign_rider(current_setting('test.ord_reassign_id')::bigint, '55555555-5555-5555-5555-555555555506'::uuid, true);
RESET ROLE;

-- Reassigned Rider 2 tries to UPDATE Rider 1's proof object to hijack ownership -> 0 rows affected, owner unchanged, confirm_delivery rejected
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555506', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555506","role":"authenticated"}', true);

UPDATE storage.objects
SET owner = '55555555-5555-5555-5555-555555555506'::uuid,
    owner_id = '55555555-5555-5555-5555-555555555506',
    metadata = '{"hijacked":true}'::jsonb
WHERE bucket_id = 'delivery-proofs'
  AND name = current_setting('test.ord_reassign_id') || '/r1proof.jpg';

SELECT throws_ok(
  $$SELECT public.confirm_delivery(
      current_setting('test.ord_reassign_id')::bigint,
      current_setting('test.pin_reassign'),
      current_setting('test.ord_reassign_id') || '/r1proof.jpg'
    )$$,
  '42501', NULL, 'reassigned rider cannot confirm delivery using prior rider proof after blocked UPDATE'
);
RESET ROLE;

SELECT results_eq(
  $$SELECT owner, owner_id FROM storage.objects WHERE bucket_id = 'delivery-proofs' AND name = current_setting('test.ord_reassign_id') || '/r1proof.jpg'$$,
  $$VALUES ('55555555-5555-5555-5555-555555555505'::uuid, '55555555-5555-5555-5555-555555555505'::text)$$,
  'delivery-proofs UPDATE policy prevented reassigned Rider 2 from altering Rider 1 proof ownership'
);

-- Admin assigns Rider 1 (now free) to 'placed' order ord_placed_cap_id -> active-job cap blocks second job
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555508', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555508","role":"authenticated"}', true);
SELECT public.admin_assign_rider(current_setting('test.ord_placed_cap_id')::bigint, '55555555-5555-5555-5555-555555555505'::uuid, false);

SELECT throws_ok(
  $$SELECT public.admin_assign_rider(current_setting('test.ord_cod_2_id')::bigint, '55555555-5555-5555-5555-555555555505'::uuid, false)$$,
  '22023', NULL, 'admin_assign_rider enforces active-job cap when rider holds a placed order'
);

SELECT is(
  (SELECT rider_id FROM public.admin_assign_rider(current_setting('test.ord_cod_2_id')::bigint, '55555555-5555-5555-5555-555555555505'::uuid, true)),
  '55555555-5555-5555-5555-555555555505'::uuid,
  'admin_assign_rider with p_force=true overrides placed order active-job cap'
);

-- Unassign ord_cod_2_id so Rider 1 holds only ord_placed_cap_id, then verify claim_delivery_job is blocked
SELECT public.admin_assign_rider(current_setting('test.ord_cod_2_id')::bigint, NULL, false);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '55555555-5555-5555-5555-555555555505', true);
SELECT set_config('request.jwt.claims', '{"sub":"55555555-5555-5555-5555-555555555505","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.claim_delivery_job(current_setting('test.ord_cod_2_id')::bigint)$$,
  '22023', NULL, 'rider pre-assigned to a placed order cannot claim a second job via claim_delivery_job'
);
RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
