BEGIN;

SELECT plan(104);

-- =============================================================================
-- 1-17: Schema objects exist
-- =============================================================================
SELECT has_sequence('public', 'order_code_seq', 'order_code_seq sequence exists');
SELECT has_table('public', 'orders', 'orders table exists');
SELECT has_table('public', 'order_secrets', 'order_secrets table exists');
SELECT has_table('public', 'order_items', 'order_items table exists');
SELECT has_table('public', 'order_item_options', 'order_item_options table exists');
SELECT has_table('public', 'order_events', 'order_events table exists');
SELECT has_table('public', 'payments', 'payments table exists');
SELECT has_table('public', 'reviews', 'reviews table exists');

SELECT has_function(
  'public',
  'create_order',
  ARRAY['bigint', 'text', 'text', 'bigint', 'text', 'text', 'jsonb'],
  'public.create_order exists'
);
SELECT has_function(
  'public',
  'customer_cancel_order',
  ARRAY['bigint', 'text'],
  'public.customer_cancel_order exists'
);
SELECT has_function(
  'public',
  'vendor_respond_order',
  ARRAY['bigint', 'boolean', 'text'],
  'public.vendor_respond_order exists'
);
SELECT has_function(
  'public',
  'vendor_update_order_status',
  ARRAY['bigint', 'text'],
  'public.vendor_update_order_status exists'
);
SELECT has_function(
  'public',
  'vendor_cancel_order',
  ARRAY['bigint', 'text'],
  'public.vendor_cancel_order exists'
);
SELECT has_function(
  'public',
  'get_order_tracking_details',
  ARRAY['bigint'],
  'public.get_order_tracking_details exists'
);
SELECT has_function(
  'public',
  'get_active_order_contact',
  ARRAY['bigint'],
  'public.get_active_order_contact exists'
);
SELECT has_function(
  'public',
  'internal_confirm_momo_payment',
  ARRAY['text', 'jsonb'],
  'public.internal_confirm_momo_payment exists'
);
SELECT has_function(
  'public',
  'internal_fail_momo_payment',
  ARRAY['text', 'jsonb'],
  'public.internal_fail_momo_payment exists'
);

-- =============================================================================
-- Seed-safe test fixtures inside transaction
-- =============================================================================
INSERT INTO public.campus_locations (zone_id, name, location_type, landmark_notes, is_active, sort_order)
SELECT dz.id, 'Test Orders Hostel OnCampus', 'hostel', 'Inside campus', true, 1
FROM public.delivery_zones AS dz
WHERE dz.code = 'on_campus';

INSERT INTO public.campus_locations (zone_id, name, location_type, landmark_notes, is_active, sort_order)
SELECT dz.id, 'Test Orders Gate NearEnvirons', 'gate', 'Main gate', true, 2
FROM public.delivery_zones AS dz
WHERE dz.code = 'near_environs';

INSERT INTO auth.users (
  id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at
) VALUES
(
  '44444444-4444-4444-4444-444444444401',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_ord_cust_a@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Ama Mensah"}'::jsonb, now(), now()
),
(
  '44444444-4444-4444-4444-444444444402',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_ord_cust_b@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Kofi Boateng","phone":"0244000002"}'::jsonb, now(), now()
),
(
  '44444444-4444-4444-4444-444444444403',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_ord_vendor1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Efua Vendor1","phone":"0244000003"}'::jsonb, now(), now()
),
(
  '44444444-4444-4444-4444-444444444404',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_ord_vendor2@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Yaw Vendor2","phone":"0244000004"}'::jsonb, now(), now()
),
(
  '44444444-4444-4444-4444-444444444405',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_ord_rider1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Kwame Rider1","phone":"0244000005"}'::jsonb, now(), now()
),
(
  '44444444-4444-4444-4444-444444444406',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_ord_rider2@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Kojo Rider2","phone":"0244000006"}'::jsonb, now(), now()
),
(
  '44444444-4444-4444-4444-444444444407',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated',
  'test_ord_admin@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(), '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Orders Admin"}'::jsonb, now(), now()
);

UPDATE public.profiles SET role = 'admin' WHERE id = '44444444-4444-4444-4444-444444444407';
UPDATE public.profiles SET role = 'rider' WHERE id IN ('44444444-4444-4444-4444-444444444405', '44444444-4444-4444-4444-444444444406');
UPDATE public.profiles SET role = 'vendor' WHERE id IN ('44444444-4444-4444-4444-444444444403', '44444444-4444-4444-4444-444444444404');

INSERT INTO public.rider_profiles (user_id, vehicle_type, plate_number, approval_status, is_approved, is_online, current_lat, current_lng, last_location_at)
VALUES
  ('44444444-4444-4444-4444-444444444405', 'motorbike', 'GR-1001-26', 'approved', true, true, 5.7100, -0.2200, now()),
  ('44444444-4444-4444-4444-444444444406', 'bicycle', NULL, 'approved', true, false, 5.7105, -0.2205, now());

-- Vendors
INSERT INTO public.vendors (name, slug, campus_location_id, min_order_pesewas, approval_status, is_active, is_open)
VALUES
(
  'Test Orders Kitchen 1',
  'test-orders-vendor-1',
  (SELECT id FROM public.campus_locations WHERE name = 'Test Orders Hostel OnCampus'),
  2000,
  'approved', true, true
),
(
  'Test Orders Kitchen 2',
  'test-orders-vendor-2',
  (SELECT id FROM public.campus_locations WHERE name = 'Test Orders Hostel OnCampus'),
  0,
  'approved', true, true
),
(
  'Test Orders Closed Kitchen',
  'test-orders-vendor-closed',
  (SELECT id FROM public.campus_locations WHERE name = 'Test Orders Hostel OnCampus'),
  0,
  'approved', true, false
),
(
  'Test Orders Pending Kitchen',
  'test-orders-vendor-pending',
  (SELECT id FROM public.campus_locations WHERE name = 'Test Orders Hostel OnCampus'),
  0,
  'pending', false, false
);

INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
VALUES
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1'), '44444444-4444-4444-4444-444444444403', 'owner'),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-2'), '44444444-4444-4444-4444-444444444404', 'owner'),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-closed'), '44444444-4444-4444-4444-444444444403', 'owner'),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-pending'), '44444444-4444-4444-4444-444444444404', 'owner');

-- Menu items for Vendor 1 and Vendor 2
INSERT INTO public.menu_items (vendor_id, name, price_pesewas, is_available)
VALUES
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1'), 'Test Orders Jollof', 3500, true),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1'), 'Test Orders Water', 500, true),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1'), 'Test Orders Boundary Dish', 9300, true),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1'), 'Test Orders OverCap Dish', 9301, true),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1'), 'Test Orders Big MoMo Dish', 14300, true),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1'), 'Test Orders Unavailable Dish', 3000, false),
  ((SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-2'), 'Test Orders Banku', 4000, true);

-- Option groups & options
INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select)
VALUES
  ((SELECT id FROM public.menu_items WHERE name = 'Test Orders Jollof' AND vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1')), 'Protein', true, 1, 1),
  ((SELECT id FROM public.menu_items WHERE name = 'Test Orders Jollof' AND vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-1')), 'Extras', false, 0, 2),
  ((SELECT id FROM public.menu_items WHERE name = 'Test Orders Banku' AND vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-orders-vendor-2')), 'Fish', true, 1, 1);

INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_available)
VALUES
  (
    (SELECT iog.id FROM public.item_option_groups iog JOIN public.menu_items mi ON mi.id = iog.menu_item_id WHERE mi.name = 'Test Orders Jollof' AND iog.name = 'Protein'),
    'Chicken', 1000, true
  ),
  (
    (SELECT iog.id FROM public.item_option_groups iog JOIN public.menu_items mi ON mi.id = iog.menu_item_id WHERE mi.name = 'Test Orders Jollof' AND iog.name = 'Protein'),
    'Beef', 1500, true
  ),
  (
    (SELECT iog.id FROM public.item_option_groups iog JOIN public.menu_items mi ON mi.id = iog.menu_item_id WHERE mi.name = 'Test Orders Jollof' AND iog.name = 'Extras'),
    'Plantain', 500, true
  ),
  (
    (SELECT iog.id FROM public.item_option_groups iog JOIN public.menu_items mi ON mi.id = iog.menu_item_id WHERE mi.name = 'Test Orders Jollof' AND iog.name = 'Extras'),
    'Sold Out Egg', 400, false
  ),
  (
    (SELECT iog.id FROM public.item_option_groups iog JOIN public.menu_items mi ON mi.id = iog.menu_item_id WHERE mi.name = 'Test Orders Banku' AND iog.name = 'Fish'),
    'Tilapia', 1000, true
  );

-- Save fixture IDs in transaction-local GUCs
SELECT set_config('test.loc_on_campus', (SELECT id::text FROM public.campus_locations WHERE name = 'Test Orders Hostel OnCampus'), true);
SELECT set_config('test.loc_near', (SELECT id::text FROM public.campus_locations WHERE name = 'Test Orders Gate NearEnvirons'), true);
SELECT set_config('test.v1_id', (SELECT id::text FROM public.vendors WHERE slug = 'test-orders-vendor-1'), true);
SELECT set_config('test.v2_id', (SELECT id::text FROM public.vendors WHERE slug = 'test-orders-vendor-2'), true);
SELECT set_config('test.v_closed_id', (SELECT id::text FROM public.vendors WHERE slug = 'test-orders-vendor-closed'), true);
SELECT set_config('test.v_pending_id', (SELECT id::text FROM public.vendors WHERE slug = 'test-orders-vendor-pending'), true);

SELECT set_config('test.item_jollof', (SELECT id::text FROM public.menu_items WHERE name = 'Test Orders Jollof'), true);
SELECT set_config('test.item_water', (SELECT id::text FROM public.menu_items WHERE name = 'Test Orders Water'), true);
SELECT set_config('test.item_boundary', (SELECT id::text FROM public.menu_items WHERE name = 'Test Orders Boundary Dish'), true);
SELECT set_config('test.item_overcap', (SELECT id::text FROM public.menu_items WHERE name = 'Test Orders OverCap Dish'), true);
SELECT set_config('test.item_momo_big', (SELECT id::text FROM public.menu_items WHERE name = 'Test Orders Big MoMo Dish'), true);
SELECT set_config('test.item_unavail', (SELECT id::text FROM public.menu_items WHERE name = 'Test Orders Unavailable Dish'), true);
SELECT set_config('test.item_v2_banku', (SELECT id::text FROM public.menu_items WHERE name = 'Test Orders Banku'), true);

SELECT set_config('test.opt_chicken', (SELECT id::text FROM public.item_options WHERE name = 'Chicken'), true);
SELECT set_config('test.opt_beef', (SELECT id::text FROM public.item_options WHERE name = 'Beef'), true);
SELECT set_config('test.opt_plantain', (SELECT id::text FROM public.item_options WHERE name = 'Plantain'), true);
SELECT set_config('test.opt_unavail_egg', (SELECT id::text FROM public.item_options WHERE name = 'Sold Out Egg'), true);
SELECT set_config('test.opt_v2_tilapia', (SELECT id::text FROM public.item_options WHERE name = 'Tilapia'), true);

-- =============================================================================
-- 18-31: Contact phone requirement, Server Pricing, Option Validation, Pickup
-- =============================================================================
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'delivery',
      'cod',
      current_setting('test.loc_on_campus')::bigint,
      'Room 12',
      NULL,
      jsonb_build_array(
        jsonb_build_object(
          'menu_item_id', current_setting('test.item_jollof')::bigint,
          'quantity', 1,
          'option_ids', jsonb_build_array(current_setting('test.opt_chicken')::bigint)
        )
      )
    )$$,
  '22023',
  NULL,
  'create_order rejects missing p_contact_phone when profiles.phone is blank'
);

-- Client tries to spoof price_pesewas = 1; server computes 3500 + 1000 + 500 = 5000 + 500 + 200 = 5700
SELECT set_config(
  'test.ord1_res',
  (SELECT public.create_order(
    current_setting('test.v1_id')::bigint,
    'delivery',
    'cod',
    current_setting('test.loc_on_campus')::bigint,
    'Room 12',
    '0244000001',
    jsonb_build_array(
      jsonb_build_object(
        'menu_item_id', current_setting('test.item_jollof')::bigint,
        'quantity', 1,
        'price_pesewas', 1,
        'unit_price_pesewas', 1,
        'option_ids', jsonb_build_array(
          current_setting('test.opt_chicken')::bigint,
          current_setting('test.opt_plantain')::bigint
        ),
        'special_instructions', 'Less pepper'
      )
    )
  )::text),
  true
);

SELECT set_config('test.ord1_id', ((current_setting('test.ord1_res')::jsonb) ->> 'order_id'), true);

SELECT is(
  ((current_setting('test.ord1_res')::jsonb) ->> 'total_pesewas')::integer,
  5700,
  'create_order ignores client prices and returns server-computed total_pesewas'
);

SELECT is(
  (SELECT phone FROM public.profiles WHERE id = '44444444-4444-4444-4444-444444444401'),
  '0244000001',
  'create_order saves p_contact_phone onto profiles.phone'
);

SELECT ok(
  ((current_setting('test.ord1_res')::jsonb) ->> 'order_code') ~ '^CD-[0-9]{6}$',
  'create_order generates CD-000001 style order_code'
);

SELECT results_eq(
  $$SELECT subtotal_pesewas, delivery_fee_pesewas, service_fee_pesewas, total_pesewas,
           commission_bps, commission_pesewas, vendor_net_pesewas, rider_payout_pesewas,
           status, payment_status
    FROM public.orders
    WHERE id = current_setting('test.ord1_id')::bigint$$,
  $$VALUES (5000, 500, 200, 5700, 1500, 750, 4250, 400, 'placed'::text, 'pending'::text)$$,
  'orders financial snapshot matches 15% commission and 80% rider payout share'
);

SELECT results_eq(
  $$SELECT item_name, unit_price_pesewas, quantity, line_total_pesewas, special_instructions
    FROM public.order_items
    WHERE order_id = current_setting('test.ord1_id')::bigint$$,
  $$VALUES ('Test Orders Jollof'::text, 5000, 1, 5000, 'Less pepper'::text)$$,
  'order_items records authoritative item snapshot and unit price with options'
);

SELECT is(
  (SELECT count(*)::int
   FROM public.order_item_options oio
   JOIN public.order_items oi ON oi.id = oio.order_item_id
   WHERE oi.order_id = current_setting('test.ord1_id')::bigint),
  2,
  'order_item_options records all selected option snapshots'
);

SELECT is(
  (SELECT count(*)::int
   FROM public.order_events
   WHERE order_id = current_setting('test.ord1_id')::bigint
     AND to_status = 'placed'),
  1,
  'create_order appends initial order_events row'
);

-- Pickup order sets delivery_fee=0, rider_payout=0, campus_location_id=NULL
SELECT set_config(
  'test.ord_pickup_id',
  ((SELECT public.create_order(
    current_setting('test.v1_id')::bigint,
    'pickup',
    'cod',
    NULL,
    NULL,
    NULL,
    jsonb_build_array(
      jsonb_build_object(
        'menu_item_id', current_setting('test.item_jollof')::bigint,
        'quantity', 1,
        'option_ids', jsonb_build_array(current_setting('test.opt_chicken')::bigint)
      )
    )
  )) ->> 'order_id'),
  true
);

SELECT results_eq(
  $$SELECT fulfillment_mode, campus_location_id, delivery_zone_id, subtotal_pesewas,
           delivery_fee_pesewas, service_fee_pesewas, total_pesewas, rider_payout_pesewas
    FROM public.orders
    WHERE id = current_setting('test.ord_pickup_id')::bigint$$,
  $$VALUES ('pickup'::text, NULL::bigint, NULL::bigint, 4500, 0, 200, 4700, 0)$$,
  'pickup order sets delivery_fee_pesewas=0, rider_payout_pesewas=0, and NULL location/zone'
);

-- Option group min_select / max_select & vendor min_order_pesewas & availability
SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object('menu_item_id', current_setting('test.item_jollof')::bigint, 'quantity', 1, 'option_ids', '[]'::jsonb)
      )
    )$$,
  '22023',
  NULL,
  'create_order rejects missing required option group (min_select = 1)'
);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object(
          'menu_item_id', current_setting('test.item_jollof')::bigint,
          'quantity', 1,
          'option_ids', jsonb_build_array(current_setting('test.opt_chicken')::bigint, current_setting('test.opt_beef')::bigint)
        )
      )
    )$$,
  '22023',
  NULL,
  'create_order rejects exceeding option group max_select = 1'
);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object('menu_item_id', current_setting('test.item_water')::bigint, 'quantity', 1)
      )
    )$$,
  '22023',
  NULL,
  'create_order rejects subtotal below vendors.min_order_pesewas'
);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object('menu_item_id', current_setting('test.item_unavail')::bigint, 'quantity', 1)
      )
    )$$,
  '22023',
  NULL,
  'create_order rejects unavailable menu item'
);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object(
          'menu_item_id', current_setting('test.item_jollof')::bigint,
          'quantity', 1,
          'option_ids', jsonb_build_array(
            current_setting('test.opt_chicken')::bigint,
            current_setting('test.opt_unavail_egg')::bigint
          )
        )
      )
    )$$,
  '22023',
  NULL,
  'create_order rejects unavailable item option'
);

-- =============================================================================
-- 32-35: Review Focus #2 (Cross-vendor / foreign option & unapproved/closed vendor)
-- =============================================================================
SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object(
          'menu_item_id', current_setting('test.item_jollof')::bigint,
          'quantity', 1,
          'option_ids', jsonb_build_array(
            current_setting('test.opt_chicken')::bigint,
            current_setting('test.opt_v2_tilapia')::bigint
          )
        )
      )
    )$$,
  '22023',
  NULL,
  'Review Focus #2: foreign option_id belonging to another item/vendor is rejected'
);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object(
          'menu_item_id', current_setting('test.item_v2_banku')::bigint,
          'quantity', 1,
          'option_ids', jsonb_build_array(current_setting('test.opt_v2_tilapia')::bigint)
        )
      )
    )$$,
  '22023',
  NULL,
  'Review Focus #2: menu_item_id belonging to another vendor is rejected'
);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v_closed_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object('menu_item_id', current_setting('test.item_jollof')::bigint, 'quantity', 1)
      )
    )$$,
  '22023',
  NULL,
  'Review Focus #2: ordering from closed vendor is rejected'
);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v_pending_id')::bigint,
      'pickup', 'cod', NULL, NULL, NULL,
      jsonb_build_array(
        jsonb_build_object('menu_item_id', current_setting('test.item_v2_banku')::bigint, 'quantity', 1)
      )
    )$$,
  '22023',
  NULL,
  'Review Focus #2: ordering from unapproved/pending vendor is rejected'
);

-- =============================================================================
-- 36-39: Review Focus #3 (COD boundary precision & MoMo over cap + rounding)
-- =============================================================================
SELECT results_eq(
  $$SELECT (res ->> 'total_pesewas')::integer, res ->> 'status'
    FROM (
      SELECT public.create_order(
        current_setting('test.v1_id')::bigint,
        'delivery', 'cod',
        current_setting('test.loc_on_campus')::bigint,
        'Exact COD cap', NULL,
        jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item_boundary')::bigint, 'quantity', 1))
      ) AS res
    ) s$$,
  $$VALUES (10000, 'placed'::text)$$,
  'Review Focus #3: COD order totaling exactly 10000 pesewas succeeds with status=placed'
);

SELECT throws_ok(
  $$SELECT public.create_order(
      current_setting('test.v1_id')::bigint,
      'delivery', 'cod',
      current_setting('test.loc_on_campus')::bigint,
      'Over COD cap', NULL,
      jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item_overcap')::bigint, 'quantity', 1))
    )$$,
  '22023',
  NULL,
  'Review Focus #3: COD order totaling 10001 pesewas is rejected'
);

SELECT set_config(
  'test.ord_momo_big_res',
  (SELECT public.create_order(
    current_setting('test.v1_id')::bigint,
    'delivery', 'momo',
    current_setting('test.loc_on_campus')::bigint,
    'Big MoMo order', NULL,
    jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item_momo_big')::bigint, 'quantity', 1))
  )::text),
  true
);

SELECT set_config('test.ord_momo_big_id', ((current_setting('test.ord_momo_big_res')::jsonb) ->> 'order_id'), true);

SELECT results_eq(
  $$SELECT ((current_setting('test.ord_momo_big_res')::jsonb) ->> 'total_pesewas')::integer,
           (current_setting('test.ord_momo_big_res')::jsonb) ->> 'status'$$,
  $$VALUES (15000, 'pending_payment'::text)$$,
  'Review Focus #3: MoMo order totaling 15000 pesewas succeeds with status=pending_payment'
);

-- Non-even commission rounding check (9301 * 1500 / 10000.0 = 1395.15 -> 1395)
SELECT set_config(
  'test.ord_momo_round_id',
  ((SELECT public.create_order(
    current_setting('test.v1_id')::bigint,
    'delivery', 'momo',
    current_setting('test.loc_on_campus')::bigint,
    'Rounding MoMo', NULL,
    jsonb_build_array(jsonb_build_object('menu_item_id', current_setting('test.item_overcap')::bigint, 'quantity', 1))
  )) ->> 'order_id'),
  true
);

SELECT results_eq(
  $$SELECT commission_pesewas, vendor_net_pesewas, total_pesewas
    FROM public.orders
    WHERE id = current_setting('test.ord_momo_round_id')::bigint$$,
  $$VALUES (1395, 7906, 10001)$$,
  'commission_pesewas rounds to nearest pesewa and vendor_net_pesewas = subtotal - commission'
);

-- =============================================================================
-- 40-50: Secret isolation, Contact access, Tracking, Rider Open-Pool RLS
-- =============================================================================
SELECT ok(
  (SELECT delivery_code FROM public.order_secrets WHERE order_id = current_setting('test.ord1_id')::bigint) ~ '^[0-9]{4}$',
  'customer can read 4-digit delivery_code from order_secrets for own order'
);

RESET ROLE;

-- Customer B isolation
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444402', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444402","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.order_secrets WHERE order_id = current_setting('test.ord1_id')::bigint),
  0,
  'other customer gets 0 rows on order_secrets'
);

SELECT throws_ok(
  $$SELECT public.get_active_order_contact(current_setting('test.ord1_id')::bigint)$$,
  '42501',
  NULL,
  'other customer cannot call get_active_order_contact'
);

SELECT throws_ok(
  $$SELECT public.get_order_tracking_details(current_setting('test.ord1_id')::bigint)$$,
  '42501',
  NULL,
  'other customer cannot call get_order_tracking_details'
);

RESET ROLE;

-- Vendor 1 staff checks
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444403', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444403","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.order_secrets WHERE order_id = current_setting('test.ord1_id')::bigint),
  0,
  'vendor staff gets 0 rows on order_secrets'
);

SELECT results_eq(
  $$SELECT res ->> 'first_name', res ->> 'phone'
    FROM (SELECT public.get_active_order_contact(current_setting('test.ord1_id')::bigint) AS res) s$$,
  $$VALUES ('Ama'::text, '0244000001'::text)$$,
  'vendor staff can retrieve active customer contact via get_active_order_contact'
);

RESET ROLE;

-- Vendor 2 staff denied on Vendor 1 order contact
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444404', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444404","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.get_active_order_contact(current_setting('test.ord1_id')::bigint)$$,
  '42501',
  NULL,
  'unrelated vendor staff cannot call get_active_order_contact'
);

RESET ROLE;

-- Unassigned Rider 1 checks
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444405', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444405","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.order_secrets WHERE order_id = current_setting('test.ord1_id')::bigint),
  0,
  'rider gets 0 rows on order_secrets'
);

SELECT throws_ok(
  $$SELECT public.get_active_order_contact(current_setting('test.ord1_id')::bigint)$$,
  '42501',
  NULL,
  'unassigned rider cannot call get_active_order_contact'
);

RESET ROLE;

-- Advance ord1 through Vendor 1 RPCs to preparing & assign Rider 1 as postgres fixture to test tracking + rider contact + open pool
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444403', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444403","role":"authenticated"}', true);

SELECT public.vendor_respond_order(current_setting('test.ord1_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord1_id')::bigint, 'preparing');

-- Also move pickup order to ready_for_pickup so we can confirm riders do NOT see pickup orders in open pool
SELECT public.vendor_respond_order(current_setting('test.ord_pickup_id')::bigint, true, NULL);
SELECT public.vendor_update_order_status(current_setting('test.ord_pickup_id')::bigint, 'preparing');
SELECT public.vendor_update_order_status(current_setting('test.ord_pickup_id')::bigint, 'ready_for_pickup');

RESET ROLE;

-- Online Rider 1 sees open-pool delivery order in preparing, not pickup order
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444405', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444405","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT
      (SELECT count(*)::int FROM public.orders WHERE id = current_setting('test.ord1_id')::bigint),
      (SELECT count(*)::int FROM public.orders WHERE id = current_setting('test.ord_pickup_id')::bigint)$$,
  $$VALUES (1, 0)$$,
  'approved online rider sees open-pool delivery order in preparing and not pickup order'
);

RESET ROLE;

-- Offline Rider 2 sees 0 open-pool delivery orders
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444406', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444406","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.orders WHERE id = current_setting('test.ord1_id')::bigint),
  0,
  'offline approved rider sees 0 open-pool delivery orders'
);

RESET ROLE;

-- Assign Rider 1 to ord1 as postgres fixture (Task 6 adds claim_delivery_job)
UPDATE public.orders
SET rider_id = '44444444-4444-4444-4444-444444444405'
WHERE id = current_setting('test.ord1_id')::bigint;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444405', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444405","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT res ->> 'first_name', res ->> 'phone'
    FROM (SELECT public.get_active_order_contact(current_setting('test.ord1_id')::bigint) AS res) s$$,
  $$VALUES ('Ama'::text, '0244000001'::text)$$,
  'assigned rider can call get_active_order_contact'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT res ->> 'first_name', res ->> 'phone', res ->> 'vehicle_type',
           (res ->> 'current_lat')::double precision, (res ->> 'current_lng')::double precision,
           ((res ->> 'last_location_at') IS NOT NULL)
    FROM (SELECT public.get_order_tracking_details(current_setting('test.ord1_id')::bigint) AS res) s$$,
  $$VALUES ('Kwame'::text, '0244000005'::text, 'motorbike'::text, 5.71::double precision, -0.22::double precision, true)$$,
  'customer can retrieve assigned rider summary and live GPS via get_order_tracking_details while active'
);

RESET ROLE;

-- =============================================================================
-- 51-65: Lifecycle & Payment RPCs
-- =============================================================================
-- Insert initialized payment rows for MoMo orders as postgres fixture
INSERT INTO public.payments (order_id, customer_id, reference, amount_pesewas, status)
VALUES
  (current_setting('test.ord_momo_big_id')::bigint, '44444444-4444-4444-4444-444444444401', 'CHOW-TEST-BIG-001', 15000, 'initialized'),
  (current_setting('test.ord_momo_round_id')::bigint, '44444444-4444-4444-4444-444444444401', 'CHOW-TEST-RND-001', 10001, 'initialized');

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.internal_confirm_momo_payment('CHOW-TEST-BIG-001', '{}'::jsonb)$$,
  '42501',
  NULL,
  'authenticated user cannot execute internal_confirm_momo_payment'
);

SELECT throws_ok(
  $$SELECT public.internal_fail_momo_payment('CHOW-TEST-BIG-001', '{}'::jsonb)$$,
  '42501',
  NULL,
  'authenticated user cannot execute internal_fail_momo_payment'
);

RESET ROLE;

-- Service role fails then confirms MoMo payment
SET LOCAL ROLE service_role;

SELECT results_eq(
  $$SELECT status, payment_status FROM public.internal_fail_momo_payment('CHOW-TEST-BIG-001', '{"gateway":"declined"}'::jsonb)$$,
  $$VALUES ('payment_failed'::text, 'failed'::text)$$,
  'service_role internal_fail_momo_payment sets payment_failed'
);

SELECT results_eq(
  $$SELECT status, payment_status FROM public.internal_confirm_momo_payment('CHOW-TEST-BIG-001', '{"gateway":"approved"}'::jsonb)$$,
  $$VALUES ('placed'::text, 'paid'::text)$$,
  'service_role internal_confirm_momo_payment transitions payment_failed to placed/paid'
);

SELECT set_config(
  'test.momo_big_events_before',
  (SELECT count(*)::text FROM public.order_events WHERE order_id = current_setting('test.ord_momo_big_id')::bigint),
  true
);

SELECT results_eq(
  $$SELECT status, payment_status FROM public.internal_confirm_momo_payment('CHOW-TEST-BIG-001', '{"gateway":"duplicate"}'::jsonb)$$,
  $$VALUES ('placed'::text, 'paid'::text)$$,
  'internal_confirm_momo_payment is idempotent on duplicate delivery'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_events WHERE order_id = current_setting('test.ord_momo_big_id')::bigint),
  current_setting('test.momo_big_events_before')::int,
  'duplicate internal_confirm_momo_payment emits zero extra order_events'
);

-- Confirm second MoMo order as well
SELECT public.internal_confirm_momo_payment('CHOW-TEST-RND-001', '{"gateway":"approved"}'::jsonb);

RESET ROLE;

-- Customer cancels paid placed MoMo order -> refund_pending
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT status, payment_status FROM public.customer_cancel_order(current_setting('test.ord_momo_big_id')::bigint, 'Changed mind')$$,
  $$VALUES ('cancelled'::text, 'refund_pending'::text)$$,
  'customer_cancel_order on paid placed MoMo order sets payment_status=refund_pending'
);

-- Customer cannot cancel ord1 once accepted/preparing
SELECT throws_ok(
  $$SELECT public.customer_cancel_order(current_setting('test.ord1_id')::bigint, 'Too late')$$,
  '22023',
  NULL,
  'customer_cancel_order fails once order is accepted or later'
);

RESET ROLE;

-- Non-staff cannot call vendor lifecycle RPCs
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444404', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444404","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.vendor_respond_order(current_setting('test.ord_momo_round_id')::bigint, true, NULL)$$,
  '42501',
  NULL,
  'other vendor staff cannot call vendor_respond_order'
);

RESET ROLE;

-- Vendor 1 lifecycle transitions & vendor_cancel_order
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444403', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444403","role":"authenticated"}', true);

-- Create & reject another paid MoMo? Test vendor_respond_order(accept=true) on ord_momo_round_id, then cancel in preparing, and test vendor reject on a fresh placed order
SELECT results_eq(
  $$SELECT status FROM public.vendor_respond_order(current_setting('test.ord_momo_round_id')::bigint, true, NULL)$$,
  $$VALUES ('accepted'::text)$$,
  'vendor_respond_order(accept=true) transitions placed to accepted'
);

SELECT throws_ok(
  $$SELECT public.vendor_update_order_status(current_setting('test.ord_momo_round_id')::bigint, 'ready_for_pickup')$$,
  '22023',
  NULL,
  'vendor_update_order_status rejects invalid jump accepted -> ready_for_pickup'
);

SELECT throws_ok(
  $$SELECT public.vendor_update_order_status(current_setting('test.ord_momo_round_id')::bigint, NULL)$$,
  '22023',
  NULL,
  'vendor_update_order_status rejects NULL p_next_status'
);

SELECT results_eq(
  $$SELECT status FROM public.vendor_update_order_status(current_setting('test.ord_momo_round_id')::bigint, 'preparing')$$,
  $$VALUES ('preparing'::text)$$,
  'vendor_update_order_status allows accepted -> preparing'
);

-- Cancel paid MoMo order in preparing -> cancelled + refund_pending
SELECT results_eq(
  $$SELECT status, payment_status FROM public.vendor_cancel_order(current_setting('test.ord_momo_round_id')::bigint, 'Power outage')$$,
  $$VALUES ('cancelled'::text, 'refund_pending'::text)$$,
  'vendor_cancel_order works in preparing and sets refund_pending on paid MoMo'
);

-- Cancel ord1 (which has Rider 1 assigned and is in preparing) -> clears rider_id = NULL
SELECT results_eq(
  $$SELECT status, rider_id FROM public.vendor_cancel_order(current_setting('test.ord1_id')::bigint, 'Ran out of rice')$$,
  $$VALUES ('cancelled'::text, NULL::uuid)$$,
  'vendor_cancel_order in preparing unassigns rider_id = NULL'
);

-- ord_pickup_id is in ready_for_pickup -> vendor_cancel_order fails
SELECT throws_ok(
  $$SELECT public.vendor_cancel_order(current_setting('test.ord_pickup_id')::bigint, 'Too late')$$,
  '22023',
  NULL,
  'vendor_cancel_order fails once order is ready_for_pickup'
);

RESET ROLE;

-- Vendor reject paid MoMo order (create fresh MoMo order, confirm via service_role, reject via vendor_respond_order)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT set_config(
  'test.ord_reject_id',
  ((SELECT public.create_order(
    current_setting('test.v1_id')::bigint,
    'pickup', 'momo', NULL, NULL, NULL,
    jsonb_build_array(
      jsonb_build_object(
        'menu_item_id', current_setting('test.item_jollof')::bigint,
        'quantity', 1,
        'option_ids', jsonb_build_array(current_setting('test.opt_chicken')::bigint)
      )
    )
  )) ->> 'order_id'),
  true
);

RESET ROLE;

INSERT INTO public.payments (order_id, customer_id, reference, amount_pesewas, status)
VALUES (current_setting('test.ord_reject_id')::bigint, '44444444-4444-4444-4444-444444444401', 'CHOW-TEST-REJ-001', 4700, 'initialized');

SET LOCAL ROLE service_role;
SELECT public.internal_confirm_momo_payment('CHOW-TEST-REJ-001', '{}'::jsonb);
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444403', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444403","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT status, payment_status FROM public.vendor_respond_order(current_setting('test.ord_reject_id')::bigint, false, 'Closed early')$$,
  $$VALUES ('cancelled'::text, 'refund_pending'::text)$$,
  'vendor_respond_order(accept=false) on paid MoMo order sets status=cancelled and payment_status=refund_pending'
);

RESET ROLE;

-- Late payment confirmation on a cancelled MoMo order sets payment_status = 'refund_pending'
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT set_config(
  'test.ord_late_momo_id',
  ((SELECT public.create_order(
    current_setting('test.v1_id')::bigint,
    'delivery', 'momo',
    current_setting('test.loc_on_campus')::bigint,
    'Late webhook test', NULL,
    jsonb_build_array(
      jsonb_build_object(
        'menu_item_id', current_setting('test.item_jollof')::bigint,
        'quantity', 1,
        'option_ids', jsonb_build_array(current_setting('test.opt_chicken')::bigint)
      )
    )
  )) ->> 'order_id'),
  true
);

RESET ROLE;

INSERT INTO public.payments (order_id, customer_id, reference, amount_pesewas, status)
VALUES (current_setting('test.ord_late_momo_id')::bigint, '44444444-4444-4444-4444-444444444401', 'CHOW-TEST-LATE-001', 5200, 'initialized');

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT public.customer_cancel_order(current_setting('test.ord_late_momo_id')::bigint, 'Cancelled before webhook');

RESET ROLE;

SET LOCAL ROLE service_role;

SELECT results_eq(
  $$SELECT status, payment_status FROM public.internal_confirm_momo_payment('CHOW-TEST-LATE-001', '{"gateway":"late_success"}'::jsonb)$$,
  $$VALUES ('cancelled'::text, 'refund_pending'::text)$$,
  'late internal_confirm_momo_payment on cancelled MoMo order sets payment_status=refund_pending'
);

SELECT is(
  (SELECT status FROM public.payments WHERE reference = 'CHOW-TEST-LATE-001'),
  'success',
  'late internal_confirm_momo_payment marks payment status=success'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_events WHERE order_id = current_setting('test.ord_late_momo_id')::bigint AND event_type = 'late_payment_refund_pending'),
  1,
  'late internal_confirm_momo_payment records late_payment_refund_pending order_event'
);

SELECT results_eq(
  $$SELECT status, payment_status FROM public.internal_confirm_momo_payment('CHOW-TEST-LATE-001', '{"gateway":"duplicate_late"}'::jsonb)$$,
  $$VALUES ('cancelled'::text, 'refund_pending'::text)$$,
  'duplicate late internal_confirm_momo_payment remains idempotent'
);

SELECT is(
  (SELECT count(*)::int FROM public.order_events WHERE order_id = current_setting('test.ord_late_momo_id')::bigint AND event_type = 'late_payment_refund_pending'),
  1,
  'duplicate late internal_confirm_momo_payment does not emit duplicate order_events'
);

-- Guard vendor_respond_order against NULL p_accept
RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT set_config(
  'test.ord_null_resp_id',
  ((SELECT public.create_order(
    current_setting('test.v1_id')::bigint,
    'pickup', 'cod', NULL, NULL, NULL,
    jsonb_build_array(
      jsonb_build_object(
        'menu_item_id', current_setting('test.item_jollof')::bigint,
        'quantity', 1,
        'option_ids', jsonb_build_array(current_setting('test.opt_chicken')::bigint)
      )
    )
  )) ->> 'order_id'),
  true
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444403', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444403","role":"authenticated"}', true);

SELECT throws_ok(
  $$SELECT public.vendor_respond_order(current_setting('test.ord_null_resp_id')::bigint, NULL, NULL)$$,
  '22023',
  NULL,
  'vendor_respond_order rejects NULL p_accept'
);

RESET ROLE;

-- =============================================================================
-- 66-83: Direct client writes blocked on orders, order_secrets, order_items,
--        order_item_options, order_events, payments
-- =============================================================================
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO public.orders (
      customer_id, vendor_id, fulfillment_mode, payment_method, payment_status, status,
      subtotal_pesewas, delivery_fee_pesewas, service_fee_pesewas, total_pesewas,
      commission_bps, commission_pesewas, vendor_net_pesewas, rider_payout_pesewas
    ) VALUES (
      '44444444-4444-4444-4444-444444444401', current_setting('test.v1_id')::bigint,
      'pickup', 'cod', 'pending', 'placed', 100, 0, 0, 100, 1500, 15, 85, 0
    )$$,
  '42501', NULL, 'direct INSERT on orders is blocked for authenticated users'
);
SELECT throws_ok(
  $$UPDATE public.orders SET total_pesewas = 1 WHERE id = current_setting('test.ord1_id')::bigint$$,
  '42501', NULL, 'direct UPDATE on orders is blocked for authenticated users'
);
SELECT throws_ok(
  $$DELETE FROM public.orders WHERE id = current_setting('test.ord1_id')::bigint$$,
  '42501', NULL, 'direct DELETE on orders is blocked for authenticated users'
);

SELECT throws_ok(
  $$INSERT INTO public.order_secrets (order_id, delivery_code) VALUES (current_setting('test.ord_pickup_id')::bigint, '9999')$$,
  '42501', NULL, 'direct INSERT on order_secrets is blocked for authenticated users'
);
SELECT throws_ok(
  $$UPDATE public.order_secrets SET delivery_code = '0000' WHERE order_id = current_setting('test.ord1_id')::bigint$$,
  '42501', NULL, 'direct UPDATE on order_secrets is blocked for authenticated users'
);
SELECT throws_ok(
  $$DELETE FROM public.order_secrets WHERE order_id = current_setting('test.ord1_id')::bigint$$,
  '42501', NULL, 'direct DELETE on order_secrets is blocked for authenticated users'
);

SELECT throws_ok(
  $$INSERT INTO public.order_items (order_id, menu_item_id, item_name, unit_price_pesewas, quantity, line_total_pesewas)
    VALUES (current_setting('test.ord1_id')::bigint, current_setting('test.item_jollof')::bigint, 'Hack', 1, 1, 1)$$,
  '42501', NULL, 'direct INSERT on order_items is blocked for authenticated users'
);
SELECT throws_ok(
  $$UPDATE public.order_items SET line_total_pesewas = 1 WHERE order_id = current_setting('test.ord1_id')::bigint$$,
  '42501', NULL, 'direct UPDATE on order_items is blocked for authenticated users'
);
SELECT throws_ok(
  $$DELETE FROM public.order_items WHERE order_id = current_setting('test.ord1_id')::bigint$$,
  '42501', NULL, 'direct DELETE on order_items is blocked for authenticated users'
);

SELECT throws_ok(
  $$INSERT INTO public.order_item_options (order_item_id, option_group_name, option_name, price_delta_pesewas)
    VALUES (1, 'Hack', 'Hack', 0)$$,
  '42501', NULL, 'direct INSERT on order_item_options is blocked for authenticated users'
);
SELECT throws_ok(
  $$UPDATE public.order_item_options SET price_delta_pesewas = 0 WHERE id > 0$$,
  '42501', NULL, 'direct UPDATE on order_item_options is blocked for authenticated users'
);
SELECT throws_ok(
  $$DELETE FROM public.order_item_options WHERE id > 0$$,
  '42501', NULL, 'direct DELETE on order_item_options is blocked for authenticated users'
);

SELECT throws_ok(
  $$INSERT INTO public.order_events (order_id, actor_role, event_type, to_status)
    VALUES (current_setting('test.ord1_id')::bigint, 'customer', 'spoof', 'delivered')$$,
  '42501', NULL, 'direct INSERT on order_events is blocked for authenticated users'
);
SELECT throws_ok(
  $$UPDATE public.order_events SET to_status = 'delivered' WHERE order_id = current_setting('test.ord1_id')::bigint$$,
  '42501', NULL, 'direct UPDATE on order_events is blocked for authenticated users'
);
SELECT throws_ok(
  $$DELETE FROM public.order_events WHERE order_id = current_setting('test.ord1_id')::bigint$$,
  '42501', NULL, 'direct DELETE on order_events is blocked for authenticated users'
);

SELECT throws_ok(
  $$INSERT INTO public.payments (order_id, customer_id, reference, amount_pesewas, status)
    VALUES (current_setting('test.ord1_id')::bigint, '44444444-4444-4444-4444-444444444401', 'SPOOF-REF', 100, 'success')$$,
  '42501', NULL, 'direct INSERT on payments is blocked for authenticated users'
);
SELECT throws_ok(
  $$UPDATE public.payments SET status = 'success' WHERE order_id = current_setting('test.ord_momo_big_id')::bigint$$,
  '42501', NULL, 'direct UPDATE on payments is blocked for authenticated users'
);
SELECT throws_ok(
  $$DELETE FROM public.payments WHERE order_id = current_setting('test.ord_momo_big_id')::bigint$$,
  '42501', NULL, 'direct DELETE on payments is blocked for authenticated users'
);

RESET ROLE;

-- =============================================================================
-- 84-92: Reviews & vendor rating trigger (fixture sets status = 'delivered')
-- =============================================================================
-- Customer B creates a second order on Vendor 1 so we can test 2 delivered orders & average
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444402', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444402","role":"authenticated"}', true);

SELECT set_config(
  'test.ord_cust_b_id',
  ((SELECT public.create_order(
    current_setting('test.v1_id')::bigint,
    'pickup', 'cod', NULL, NULL, NULL,
    jsonb_build_array(
      jsonb_build_object(
        'menu_item_id', current_setting('test.item_jollof')::bigint,
        'quantity', 1,
        'option_ids', jsonb_build_array(current_setting('test.opt_chicken')::bigint)
      )
    )
  )) ->> 'order_id'),
  true
);

RESET ROLE;

-- Mark Customer A's ord_pickup_id as delivered as postgres fixture; leave Customer B's order as placed first
UPDATE public.orders
SET status = 'delivered', delivered_at = now()
WHERE id = current_setting('test.ord_pickup_id')::bigint;

-- Customer A cannot review Customer B's non-delivered order, nor own cancelled order
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO public.reviews (order_id, customer_id, vendor_id, rating, comment)
    VALUES (
      current_setting('test.ord1_id')::bigint,
      '44444444-4444-4444-4444-444444444401',
      current_setting('test.v1_id')::bigint,
      5, 'Cancelled order'
    )$$,
  '42501', NULL, 'customer cannot review own non-delivered order'
);

RESET ROLE;

-- Customer B cannot review Customer A's delivered order
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444402', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444402","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO public.reviews (order_id, customer_id, vendor_id, rating, comment)
    VALUES (
      current_setting('test.ord_pickup_id')::bigint,
      '44444444-4444-4444-4444-444444444402',
      current_setting('test.v1_id')::bigint,
      1, 'Not my order'
    )$$,
  '42501', NULL, 'customer cannot review another customer delivered order'
);

SELECT throws_ok(
  $$INSERT INTO public.reviews (order_id, customer_id, vendor_id, rating, comment)
    VALUES (
      current_setting('test.ord_cust_b_id')::bigint,
      '44444444-4444-4444-4444-444444444402',
      current_setting('test.v1_id')::bigint,
      5, 'Not delivered yet'
    )$$,
  '42501', NULL, 'customer cannot review own placed (not yet delivered) order'
);

RESET ROLE;

-- Customer A reviews own delivered order (rating 5)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT lives_ok(
  $$INSERT INTO public.reviews (order_id, customer_id, vendor_id, rating, comment)
    VALUES (
      current_setting('test.ord_pickup_id')::bigint,
      '44444444-4444-4444-4444-444444444401',
      current_setting('test.v1_id')::bigint,
      5, 'Fast pickup and tasty jollof'
    )$$,
  'customer can review own delivered order'
);

SELECT results_eq(
  $$SELECT rating_avg, rating_count FROM public.vendors WHERE id = current_setting('test.v1_id')::bigint$$,
  $$VALUES (5.00::numeric(3,2), 1)$$,
  'review trigger updates vendors.rating_avg and rating_count after first review'
);

SELECT throws_ok(
  $$INSERT INTO public.reviews (order_id, customer_id, vendor_id, rating, comment)
    VALUES (
      current_setting('test.ord_pickup_id')::bigint,
      '44444444-4444-4444-4444-444444444401',
      current_setting('test.v1_id')::bigint,
      4, 'Duplicate review'
    )$$,
  '23505', NULL, 'customer cannot review the same delivered order twice'
);

RESET ROLE;

-- Mark Customer B's order delivered and insert second review (rating 4) -> avg 4.50, count 2
UPDATE public.orders
SET status = 'delivered', delivered_at = now()
WHERE id = current_setting('test.ord_cust_b_id')::bigint;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444402', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444402","role":"authenticated"}', true);

SELECT lives_ok(
  $$INSERT INTO public.reviews (order_id, customer_id, vendor_id, rating, comment)
    VALUES (
      current_setting('test.ord_cust_b_id')::bigint,
      '44444444-4444-4444-4444-444444444402',
      current_setting('test.v1_id')::bigint,
      4, 'Good portion'
    )$$,
  'second customer can review second delivered order'
);

SELECT results_eq(
  $$SELECT rating_avg, rating_count FROM public.vendors WHERE id = current_setting('test.v1_id')::bigint$$,
  $$VALUES (4.50::numeric(3,2), 2)$$,
  'review trigger recalculates vendors.rating_avg=4.50 and rating_count=2'
);

RESET ROLE;

SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);

SELECT is(
  (SELECT count(*)::int FROM public.reviews WHERE vendor_id = current_setting('test.v1_id')::bigint),
  2,
  'anon can SELECT reviews'
);

RESET ROLE;

-- Terminal orders (delivered / cancelled) must redact rider live GPS and phone in get_order_tracking_details
UPDATE public.orders
SET rider_id = '44444444-4444-4444-4444-444444444405'
WHERE id IN (
  current_setting('test.ord_cust_b_id')::bigint,
  current_setting('test.ord_late_momo_id')::bigint
);

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444402', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444402","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT res ->> 'first_name', res ->> 'vehicle_type', res ->> 'phone',
           res ->> 'current_lat', res ->> 'current_lng', res ->> 'last_location_at'
    FROM (SELECT public.get_order_tracking_details(current_setting('test.ord_cust_b_id')::bigint) AS res) s$$,
  $$VALUES ('Kwame'::text, 'motorbike'::text, NULL::text, NULL::text, NULL::text, NULL::text)$$,
  'get_order_tracking_details hides rider phone and live GPS on delivered orders'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '44444444-4444-4444-4444-444444444401', true);
SELECT set_config('request.jwt.claims', '{"sub":"44444444-4444-4444-4444-444444444401","role":"authenticated"}', true);

SELECT results_eq(
  $$SELECT res ->> 'first_name', res ->> 'vehicle_type', res ->> 'phone',
           res ->> 'current_lat', res ->> 'current_lng', res ->> 'last_location_at'
    FROM (SELECT public.get_order_tracking_details(current_setting('test.ord_late_momo_id')::bigint) AS res) s$$,
  $$VALUES ('Kwame'::text, 'motorbike'::text, NULL::text, NULL::text, NULL::text, NULL::text)$$,
  'get_order_tracking_details hides rider phone and live GPS on cancelled orders'
);

RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
