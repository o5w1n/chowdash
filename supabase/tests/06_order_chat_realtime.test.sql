BEGIN;

SELECT plan(61);

-- =============================================================================
-- 1-6: Schema objects, index, RLS, RPC, and supabase_realtime publication
-- =============================================================================
SELECT has_table('public', 'order_messages', 'order_messages table exists');

SELECT ok(
  EXISTS (
    SELECT 1
    FROM pg_indexes
    WHERE schemaname = 'public'
      AND tablename = 'order_messages'
      AND indexname = 'order_messages_order_created_idx'
  ),
  'order_messages_order_created_idx composite index exists'
);

SELECT is(
  (
    SELECT rowsecurity
    FROM pg_tables
    WHERE schemaname = 'public'
      AND tablename = 'order_messages'
  ),
  true,
  'RLS is enabled on public.order_messages'
);

SELECT has_function(
  'public',
  'send_order_message',
  ARRAY['bigint', 'text'],
  'public.send_order_message(bigint, text) exists'
);

SELECT results_eq(
  $$SELECT tablename::text COLLATE "default"
    FROM pg_publication_tables
    WHERE pubname = 'supabase_realtime'
      AND schemaname = 'public'
      AND tablename IN ('orders', 'order_messages')
    ORDER BY 1$$,
  $$VALUES ('order_messages'::text), ('orders'::text)$$,
  'orders and order_messages are published to supabase_realtime'
);

-- =============================================================================
-- Seed-safe fixtures inside transaction
-- =============================================================================
INSERT INTO public.campus_locations (zone_id, name, location_type, landmark_notes, is_active, sort_order)
SELECT dz.id, 'Test Chat Hostel OnCampus', 'hostel', 'Near library gate', true, 1
FROM public.delivery_zones AS dz
WHERE dz.code = 'on_campus';

INSERT INTO auth.users (
  id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at
) VALUES
(
  '66666666-6666-6666-6666-666666666601',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_chat_cust1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Cust One","phone":"0246000001"}'::jsonb, now(), now()
),
(
  '66666666-6666-6666-6666-666666666602',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_chat_cust2@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Cust Two","phone":"0246000002"}'::jsonb, now(), now()
),
(
  '66666666-6666-6666-6666-666666666603',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_chat_vendor1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Vendor One","phone":"0246000003"}'::jsonb, now(), now()
),
(
  '66666666-6666-6666-6666-666666666604',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_chat_rider1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Rider One","phone":"0246000004"}'::jsonb, now(), now()
),
(
  '66666666-6666-6666-6666-666666666605',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_chat_rider2@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Rider Two","phone":"0246000005"}'::jsonb, now(), now()
),
(
  '66666666-6666-6666-6666-666666666606',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_chat_rider3@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Rider Three","phone":"0246000006"}'::jsonb, now(), now()
),
(
  '66666666-6666-6666-6666-666666666607',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_chat_admin@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Chat Admin","phone":"0246000007"}'::jsonb, now(), now()
);

UPDATE public.profiles SET role = 'admin' WHERE id = '66666666-6666-6666-6666-666666666607';
UPDATE public.profiles SET role = 'rider' WHERE id IN (
  '66666666-6666-6666-6666-666666666604',
  '66666666-6666-6666-6666-666666666605',
  '66666666-6666-6666-6666-666666666606'
);
UPDATE public.profiles SET role = 'vendor' WHERE id = '66666666-6666-6666-6666-666666666603';

INSERT INTO public.rider_profiles (user_id, vehicle_type, plate_number, approval_status, is_approved, is_online, cash_on_hand_pesewas)
VALUES
  ('66666666-6666-6666-6666-666666666604', 'motorbike', 'GR-6001-26', 'approved', true, true, 0),
  ('66666666-6666-6666-6666-666666666605', 'motorbike', 'GR-6002-26', 'approved', true, true, 0),
  ('66666666-6666-6666-6666-666666666606', 'bicycle', NULL, 'approved', true, true, 0);

INSERT INTO public.vendors (name, slug, campus_location_id, min_order_pesewas, approval_status, is_active, is_open)
VALUES
  ('Test Chat Kitchen', 'test-chat-vendor-1', (SELECT id FROM public.campus_locations WHERE name = 'Test Chat Hostel OnCampus'), 0, 'approved', true, true);

INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
VALUES
  ((SELECT id FROM public.vendors WHERE slug = 'test-chat-vendor-1'), '66666666-6666-6666-6666-666666666603', 'owner');

INSERT INTO public.menu_items (vendor_id, name, price_pesewas, is_available)
VALUES
  ((SELECT id FROM public.vendors WHERE slug = 'test-chat-vendor-1'), 'Test Chat Jollof', 4500, true);

SELECT set_config('test.loc_id', (SELECT id::text FROM public.campus_locations WHERE name = 'Test Chat Hostel OnCampus'), true);
SELECT set_config('test.v1_id', (SELECT id::text FROM public.vendors WHERE slug = 'test-chat-vendor-1'), true);
SELECT set_config('test.item1_id', (SELECT id::text FROM public.menu_items WHERE name = 'Test Chat Jollof'), true);

-- Create orders as Customer 1
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);

SELECT set_config('test.ord_chat_1_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'cod', current_setting('test.loc_id')::bigint, 'Room 101', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_chat_cancel_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'cod', current_setting('test.loc_id')::bigint, 'Room 102', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_pickup_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'pickup', 'cod', NULL, NULL, NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

SELECT set_config('test.ord_accepted_id', ((SELECT public.create_order(
  current_setting('test.v1_id')::bigint, 'delivery', 'cod', current_setting('test.loc_id')::bigint, 'Room 103', NULL,
  jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item1_id')::bigint, 'quantity', 1))
)) ->> 'order_id'), true);

RESET ROLE;

-- Advance order statuses as Vendor 1
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666603', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666603","role":"authenticated"}', true);

SELECT public.vendor_respond_order(current_setting('test.ord_chat_1_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_chat_1_id')::bigint, 'preparing');

SELECT public.vendor_respond_order(current_setting('test.ord_chat_cancel_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_chat_cancel_id')::bigint, 'preparing');

SELECT public.vendor_respond_order(current_setting('test.ord_pickup_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_pickup_id')::bigint, 'preparing');

SELECT public.vendor_respond_order(current_setting('test.ord_accepted_id')::bigint, true, NULL);

RESET ROLE;

-- Save delivery PIN for ord_chat_1 as postgres
SELECT set_config('test.pin_chat_1', (SELECT delivery_code FROM public.order_secrets WHERE order_id = current_setting('test.ord_chat_1_id')::bigint), true);

-- Test 6: anon cannot execute send_order_message
SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);
SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Anon msg')$$,
  '42501', NULL, 'anon cannot call send_order_message'
);
RESET ROLE;

-- =============================================================================
-- 7-13: Pre-claim eligibility & unauthorized caller blocks
-- =============================================================================
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_pickup_id')::bigint, 'Pickup chat?')$$,
  '22023', NULL, 'send_order_message rejects pickup orders'
);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_accepted_id')::bigint, 'Accepted chat?')$$,
  '22023', NULL, 'send_order_message rejects orders not in preparing..picked_up'
);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Before rider claims')$$,
  '22023', NULL, 'send_order_message rejects delivery orders before a rider is assigned'
);
RESET ROLE;

-- Open-pool Rider 3 cannot send_order_message or get_active_order_contact on unassigned preparing order
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666606', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666606","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Open pool ping')$$,
  '42501', NULL, 'unassigned open-pool rider cannot call send_order_message'
);

SELECT throws_ok(
  $$SELECT public.get_active_order_contact(current_setting('test.ord_chat_1_id')::bigint)$$,
  '42501', NULL, 'unassigned open-pool rider cannot call get_active_order_contact'
);
RESET ROLE;

-- Vendor staff cannot send_order_message
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666603', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666603","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Vendor ping')$$,
  '42501', NULL, 'vendor staff cannot call send_order_message'
);
RESET ROLE;

-- Unrelated Customer 2 cannot send_order_message
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666602', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666602","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Other customer')$$,
  '42501', NULL, 'unrelated customer cannot call send_order_message'
);
RESET ROLE;

-- =============================================================================
-- 14-29: Assigned chat in preparing, body validation, RLS visibility & write blocks
-- =============================================================================
-- Rider 1 claims ord_chat_1 in preparing
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666604', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666604","role":"authenticated"}', true);
SELECT public.claim_delivery_job(current_setting('test.ord_chat_1_id')::bigint);
RESET ROLE;

-- Customer 1 tests body validation and sends trimmed message
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, '   ')$$,
  '22023', NULL, 'send_order_message rejects whitespace-only body'
);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, repeat('a', 1001))$$,
  '22023', NULL, 'send_order_message rejects body > 1000 chars'
);

SELECT results_eq(
  $$SELECT sender_role, body
    FROM public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, '  Please call when outside  ')$$,
  $$VALUES ('customer'::text, 'Please call when outside'::text)$$,
  'customer can send trimmed message while order is preparing with assigned rider'
);
RESET ROLE;

-- Assigned Rider 1 sends message and accesses contact details
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666604', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666604","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT sender_role, body
    FROM public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'On my way to pick up!')$$,
  $$VALUES ('rider'::text, 'On my way to pick up!'::text)$$,
  'assigned rider can send message while order is preparing'
);

SELECT results_eq(
  $$SELECT c ->> 'first_name', c ->> 'phone'
    FROM public.get_active_order_contact(current_setting('test.ord_chat_1_id')::bigint) AS c$$,
  $$VALUES ('Cust'::text, '0246000001'::text)$$,
  'assigned rider can read customer contact details via get_active_order_contact'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  2,
  'assigned rider can SELECT order_messages'
);
RESET ROLE;

-- Customer 1, Admin see 2 messages; Vendor 1, Customer 2, Rider 3, anon see 0; direct writes blocked
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  2,
  'order customer can SELECT order_messages'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666607', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666607","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  2,
  'admin can SELECT all order_messages'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666603', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666603","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  0,
  'vendor staff cannot SELECT order_messages'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666602', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666602","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  0,
  'unrelated customer cannot SELECT order_messages'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666606', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666606","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  0,
  'unassigned rider cannot SELECT order_messages'
);
SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Hijack chat')$$,
  '42501', NULL, 'unassigned rider cannot send message on another rider order'
);
RESET ROLE;

SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  0,
  'anon sees 0 rows in order_messages'
);
RESET ROLE;

-- Direct client INSERT / UPDATE / DELETE blocked on order_messages
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO public.order_messages (order_id, sender_id, sender_role, body)
    VALUES (current_setting('test.ord_chat_1_id')::bigint, '66666666-6666-6666-6666-666666666601', 'customer', 'Direct insert')$$,
  '42501', NULL, 'direct INSERT on order_messages is blocked'
);
SELECT throws_ok(
  $$UPDATE public.order_messages SET body = 'Tampered' WHERE order_id = current_setting('test.ord_chat_1_id')::bigint$$,
  '42501', NULL, 'direct UPDATE on order_messages is blocked'
);
SELECT throws_ok(
  $$DELETE FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint$$,
  '42501', NULL, 'direct DELETE on order_messages is blocked'
);
RESET ROLE;

-- =============================================================================
-- 30-37: ready_for_pickup chat + Review Focus #5A (rider_unclaim_delivery)
-- =============================================================================
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666603', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666603","role":"authenticated"}', true);
SELECT public.vendor_update_order_status(current_setting('test.ord_chat_1_id')::bigint, 'ready_for_pickup');
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666604', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666604","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT sender_role, body
    FROM public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'At the restaurant gate')$$,
  $$VALUES ('rider'::text, 'At the restaurant gate'::text)$$,
  'assigned rider can send message while order is ready_for_pickup'
);

SELECT is(
  (SELECT rider_id FROM public.rider_unclaim_delivery(current_setting('test.ord_chat_1_id')::bigint, 'Flat tire')),
  NULL::uuid,
  'rider_unclaim_delivery clears rider_id'
);

-- Review Focus #5: Rider 1 immediately loses SELECT, send_order_message, and get_active_order_contact
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  0,
  'Review Focus #5: former rider immediately loses SELECT access on order_messages after unclaim'
);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Post-unclaim message')$$,
  '42501', NULL, 'Review Focus #5: former rider immediately loses send_order_message after unclaim'
);

SELECT throws_ok(
  $$SELECT public.get_active_order_contact(current_setting('test.ord_chat_1_id')::bigint)$$,
  '42501', NULL, 'Review Focus #5: former rider immediately loses get_active_order_contact after unclaim'
);
RESET ROLE;

-- While unclaimed in ready_for_pickup, customer cannot send (rider_id IS NULL) but can read history; open-pool Rider 3 sees 0 messages
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Hello?')$$,
  '22023', NULL, 'customer cannot send message while order is unclaimed (rider_id IS NULL)'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  3,
  'customer still sees prior order_messages history while awaiting new rider'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666606', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666606","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  0,
  'open-pool online rider sees 0 order_messages for unclaimed ready_for_pickup order'
);
RESET ROLE;

-- =============================================================================
-- 38-47: picked_up chat + Review Focus #5B (admin_assign_rider reassignment)
-- =============================================================================
-- Rider 2 claims ord_chat_1 and marks picked_up
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666605', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666605","role":"authenticated"}', true);

SELECT public.claim_delivery_job(current_setting('test.ord_chat_1_id')::bigint);
SELECT public.rider_mark_picked_up(current_setting('test.ord_chat_1_id')::bigint);

SELECT results_eq(
  $$SELECT sender_role, body
    FROM public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Picked up, heading over')$$,
  $$VALUES ('rider'::text, 'Picked up, heading over'::text)$$,
  'newly assigned rider can send message in picked_up'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT sender_role, body
    FROM public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Great, see you soon')$$,
  $$VALUES ('customer'::text, 'Great, see you soon'::text)$$,
  'customer can send message in picked_up'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666605', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666605","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  5,
  'assigned Rider 2 can SELECT all 5 order_messages'
);

SELECT results_eq(
  $$SELECT c ->> 'first_name', c ->> 'phone'
    FROM public.get_active_order_contact(current_setting('test.ord_chat_1_id')::bigint) AS c$$,
  $$VALUES ('Cust'::text, '0246000001'::text)$$,
  'assigned Rider 2 can call get_active_order_contact while picked_up'
);
RESET ROLE;

-- Admin reassigns ord_chat_1 from Rider 2 to Rider 1 while picked_up
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666607', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666607","role":"authenticated"}', true);
SELECT public.admin_assign_rider(current_setting('test.ord_chat_1_id')::bigint, '66666666-6666-6666-6666-666666666604'::uuid, true);
RESET ROLE;

-- Review Focus #5: Rider 2 immediately loses SELECT, send_order_message, and get_active_order_contact
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666605', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666605","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  0,
  'Review Focus #5: reassigned-off Rider 2 immediately loses SELECT access on order_messages'
);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'Reassigned out')$$,
  '42501', NULL, 'Review Focus #5: reassigned-off Rider 2 immediately loses send_order_message'
);

SELECT throws_ok(
  $$SELECT public.get_active_order_contact(current_setting('test.ord_chat_1_id')::bigint)$$,
  '42501', NULL, 'Review Focus #5: reassigned-off Rider 2 immediately loses get_active_order_contact'
);
RESET ROLE;

-- Newly assigned Rider 1 now has SELECT, send_order_message, and get_active_order_contact access
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666604', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666604","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  5,
  'reassigned-in Rider 1 can SELECT order_messages'
);

SELECT results_eq(
  $$SELECT sender_role, body
    FROM public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'New rider taking over')$$,
  $$VALUES ('rider'::text, 'New rider taking over'::text)$$,
  'reassigned-in Rider 1 can send_order_message'
);

SELECT results_eq(
  $$SELECT c ->> 'first_name', c ->> 'phone'
    FROM public.get_active_order_contact(current_setting('test.ord_chat_1_id')::bigint) AS c$$,
  $$VALUES ('Cust'::text, '0246000001'::text)$$,
  'reassigned-in Rider 1 can call get_active_order_contact'
);

-- =============================================================================
-- 48-60: Read-only on delivered & cancelled + Admin chat
-- =============================================================================
-- Rider 1 uploads delivery proof and confirms delivery -> delivered
INSERT INTO storage.objects (bucket_id, name, owner, owner_id)
VALUES (
  'delivery-proofs',
  current_setting('test.ord_chat_1_id') || '/proof.jpg',
  '66666666-6666-6666-6666-666666666604'::uuid,
  '66666666-6666-6666-6666-666666666604'
);

SELECT public.confirm_delivery(
  current_setting('test.ord_chat_1_id')::bigint,
  current_setting('test.pin_chat_1'),
  current_setting('test.ord_chat_1_id') || '/proof.jpg'
);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'After delivered rider')$$,
  '22023', NULL, 'assigned rider cannot send_order_message once order is delivered'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  6,
  'assigned rider can still SELECT message history after order is delivered'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'After delivered customer')$$,
  '22023', NULL, 'customer cannot send_order_message once order is delivered'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  6,
  'customer can still SELECT message history after order is delivered'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666607', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666607","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_1_id')::bigint, 'After delivered admin')$$,
  '22023', NULL, 'admin cannot send_order_message once order is delivered'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  6,
  'admin can still SELECT message history after order is delivered'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666605', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666605","role":"authenticated"}', true);
SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_1_id')::bigint),
  0,
  'former Rider 2 still sees 0 order_messages after delivery'
);
RESET ROLE;

-- Admin assigns Rider 2 to ord_chat_cancel (preparing), sends admin message, then cancels order
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666607', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666607","role":"authenticated"}', true);

SELECT public.admin_assign_rider(current_setting('test.ord_chat_cancel_id')::bigint, '66666666-6666-6666-6666-666666666605'::uuid, false);

SELECT results_eq(
  $$SELECT sender_role, body
    FROM public.send_order_message(current_setting('test.ord_chat_cancel_id')::bigint, 'Dispatch note from admin')$$,
  $$VALUES ('admin'::text, 'Dispatch note from admin'::text)$$,
  'admin can send_order_message on active assigned delivery order with sender_role=admin'
);

SELECT public.admin_cancel_order(current_setting('test.ord_chat_cancel_id')::bigint, 'Vendor closed');
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666601', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666601","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_cancel_id')::bigint, 'After cancel customer')$$,
  '22023', NULL, 'customer cannot send_order_message once order is cancelled'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_cancel_id')::bigint),
  1,
  'customer can still SELECT message history after order is cancelled'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666605', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666605","role":"authenticated"}', true);

-- admin_cancel_order clears rider_id = NULL, so released Rider 2 immediately loses send & SELECT access
SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_cancel_id')::bigint, 'After cancel rider')$$,
  '42501', NULL, 'released rider cannot send_order_message once admin_cancel_order clears rider_id'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_cancel_id')::bigint),
  0,
  'released rider loses SELECT access on order_messages after admin_cancel_order clears rider_id'
);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '66666666-6666-6666-6666-666666666607', true);
SELECT set_config('request.jwt.claims', '{"sub":"66666666-6666-6666-6666-666666666607","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.send_order_message(current_setting('test.ord_chat_cancel_id')::bigint, 'After cancel admin')$$,
  '22023', NULL, 'admin cannot send_order_message once order is cancelled'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_messages WHERE order_id = current_setting('test.ord_chat_cancel_id')::bigint),
  1,
  'admin can still SELECT message history after order is cancelled'
);
RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
