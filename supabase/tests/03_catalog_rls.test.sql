BEGIN;

SELECT plan(55);

-- 1-6: Schema objects exist
SELECT has_table('public', 'menu_categories', 'menu_categories table exists');
SELECT has_table('public', 'menu_items', 'menu_items table exists');
SELECT has_table('public', 'item_option_groups', 'item_option_groups table exists');
SELECT has_table('public', 'item_options', 'item_options table exists');
SELECT has_table('public', 'favorites', 'favorites table exists');
SELECT has_trigger('public', 'menu_items', 'set_menu_items_updated_at', 'menu_items has set_updated_at trigger');

-- Seed-safe test fixtures inside transaction
INSERT INTO public.campus_locations (zone_id, name, location_type, landmark_notes, is_active, sort_order)
SELECT
  dz.id,
  'Test Catalog Hostel',
  'hostel',
  'Near Academic City catalog gate',
  true,
  1
FROM public.delivery_zones AS dz
WHERE dz.code = 'on_campus';

INSERT INTO auth.users (
  id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at
) VALUES
(
  '33333333-3333-3333-3333-333333333301',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_cat_vendor1@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Catalog Vendor 1"}'::jsonb,
  now(),
  now()
),
(
  '33333333-3333-3333-3333-333333333302',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_cat_vendor2@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Catalog Vendor 2"}'::jsonb,
  now(),
  now()
),
(
  '33333333-3333-3333-3333-333333333303',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_cat_cust_a@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Catalog Customer A"}'::jsonb,
  now(),
  now()
),
(
  '33333333-3333-3333-3333-333333333304',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_cat_cust_b@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Catalog Customer B"}'::jsonb,
  now(),
  now()
),
(
  '33333333-3333-3333-3333-333333333305',
  '00000000-0000-0000-0000-000000000000',
  'authenticated',
  'authenticated',
  'test_cat_admin@chowdash.test',
  extensions.crypt('Password123!', extensions.gen_salt('bf')),
  now(),
  '{"provider":"email","providers":["email"]}'::jsonb,
  '{"full_name":"Catalog Admin"}'::jsonb,
  now(),
  now()
);

UPDATE public.profiles
SET role = 'admin'
WHERE id = '33333333-3333-3333-3333-333333333305';

-- Vendor 1 owner applies (pending)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333301', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333301","role":"authenticated"}', true);

SELECT public.apply_as_vendor(
  'Test Catalog Kitchen 1',
  'test-cat-vendor-1',
  'Rice and grills',
  ARRAY['rice'],
  (SELECT id FROM public.campus_locations WHERE name = 'Test Catalog Hostel'),
  'Stand 1',
  '0241111101'
);

-- 7-14: Pending vendor staff can draft full menu & option groups, and CHECK constraints hold
SELECT lives_ok(
  $$INSERT INTO public.menu_categories (vendor_id, name, sort_order)
    VALUES ((SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'), 'Main Dishes', 1)$$,
  'staff of pending vendor can create menu_categories for own store'
);

SELECT lives_ok(
  $$INSERT INTO public.menu_items (vendor_id, category_id, name, description, price_pesewas, is_popular, sort_order)
    VALUES (
      (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'),
      (SELECT id FROM public.menu_categories WHERE name = 'Main Dishes' AND vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1')),
      'Jollof Rice',
      'Smoky party jollof',
      3500,
      true,
      1
    )$$,
  'staff of pending vendor can create menu_items for own store'
);

SELECT lives_ok(
  $$INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (
      (SELECT mi.id FROM public.menu_items AS mi JOIN public.vendors AS v ON v.id = mi.vendor_id WHERE v.slug = 'test-cat-vendor-1' AND mi.name = 'Jollof Rice'),
      'Choose Protein',
      true,
      1,
      1,
      1
    )$$,
  'staff of pending vendor can create item_option_groups for own store'
);

SELECT lives_ok(
  $$INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, sort_order)
    VALUES (
      (SELECT iog.id
       FROM public.item_option_groups AS iog
       JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
       JOIN public.vendors AS v ON v.id = mi.vendor_id
       WHERE v.slug = 'test-cat-vendor-1' AND iog.name = 'Choose Protein'),
      'Grilled Chicken',
      1000,
      true,
      1
    )$$,
  'staff of pending vendor can create item_options for own store'
);

SELECT throws_ok(
  $$INSERT INTO public.menu_items (vendor_id, name, price_pesewas)
    VALUES ((SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'), 'Bad Price Item', -100)$$,
  '23514',
  NULL,
  'menu_items rejects negative price_pesewas'
);

SELECT throws_ok(
  $$INSERT INTO public.item_option_groups (menu_item_id, name, min_select, max_select)
    VALUES (
      (SELECT mi.id FROM public.menu_items AS mi JOIN public.vendors AS v ON v.id = mi.vendor_id WHERE v.slug = 'test-cat-vendor-1' AND mi.name = 'Jollof Rice'),
      'Invalid Bounds',
      2,
      1
    )$$,
  '23514',
  NULL,
  'item_option_groups rejects max_select < min_select'
);

SELECT throws_ok(
  $$INSERT INTO public.item_option_groups (menu_item_id, name, min_select, max_select)
    VALUES (
      (SELECT mi.id FROM public.menu_items AS mi JOIN public.vendors AS v ON v.id = mi.vendor_id WHERE v.slug = 'test-cat-vendor-1' AND mi.name = 'Jollof Rice'),
      'Zero Max',
      0,
      0
    )$$,
  '23514',
  NULL,
  'item_option_groups rejects max_select < 1'
);

SELECT throws_ok(
  $$INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas)
    VALUES (
      (SELECT iog.id
       FROM public.item_option_groups AS iog
       JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
       JOIN public.vendors AS v ON v.id = mi.vendor_id
       WHERE v.slug = 'test-cat-vendor-1' AND iog.name = 'Choose Protein'),
      'Negative Delta',
      -50
    )$$,
  '23514',
  NULL,
  'item_options rejects negative price_delta_pesewas'
);

RESET ROLE;

-- Vendor 2 owner applies (pending)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333302', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333302","role":"authenticated"}', true);

SELECT public.apply_as_vendor(
  'Test Catalog Kitchen 2',
  'test-cat-vendor-2',
  'Banku and tilapia',
  ARRAY['local'],
  (SELECT id FROM public.campus_locations WHERE name = 'Test Catalog Hostel'),
  'Stand 2',
  '0241111102'
);

RESET ROLE;

-- 15-22: Pending vendor catalog is hidden from anon and customers
SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);

SELECT is(
  (SELECT count(*)::int FROM public.menu_categories WHERE name = 'Main Dishes'),
  0,
  'anon cannot SELECT menu_categories of pending vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.menu_items WHERE name = 'Jollof Rice'),
  0,
  'anon cannot SELECT menu_items of pending vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.item_option_groups WHERE name = 'Choose Protein'),
  0,
  'anon cannot SELECT item_option_groups of pending vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.item_options WHERE name = 'Grilled Chicken'),
  0,
  'anon cannot SELECT item_options of pending vendor'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333303', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333303","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.menu_categories WHERE name = 'Main Dishes'),
  0,
  'customer cannot SELECT menu_categories of pending vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.menu_items WHERE name = 'Jollof Rice'),
  0,
  'customer cannot SELECT menu_items of pending vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.item_option_groups WHERE name = 'Choose Protein'),
  0,
  'customer cannot SELECT item_option_groups of pending vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.item_options WHERE name = 'Grilled Chicken'),
  0,
  'customer cannot SELECT item_options of pending vendor'
);

RESET ROLE;

-- Admin approves Vendor 1 and Vendor 2 (both become approved and is_active = true)
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333305', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333305","role":"authenticated"}', true);

SELECT public.admin_review_vendor_application(
  (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'),
  'approved',
  NULL
);

SELECT public.admin_review_vendor_application(
  (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-2'),
  'approved',
  NULL
);

RESET ROLE;

-- 23-30: Approved & active vendor catalog is visible to anon and customers
SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);

SELECT is(
  (SELECT count(*)::int FROM public.menu_categories WHERE name = 'Main Dishes'),
  1,
  'anon can SELECT menu_categories of approved active vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.menu_items WHERE name = 'Jollof Rice'),
  1,
  'anon can SELECT menu_items of approved active vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.item_option_groups WHERE name = 'Choose Protein'),
  1,
  'anon can SELECT item_option_groups of approved active vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.item_options WHERE name = 'Grilled Chicken'),
  1,
  'anon can SELECT item_options of approved active vendor'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333303', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333303","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.menu_categories WHERE name = 'Main Dishes'),
  1,
  'customer can SELECT menu_categories of approved active vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.menu_items WHERE name = 'Jollof Rice'),
  1,
  'customer can SELECT menu_items of approved active vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.item_option_groups WHERE name = 'Choose Protein'),
  1,
  'customer can SELECT item_option_groups of approved active vendor'
);

SELECT is(
  (SELECT count(*)::int FROM public.item_options WHERE name = 'Grilled Chicken'),
  1,
  'customer can SELECT item_options of approved active vendor'
);

RESET ROLE;

-- 31-42: Vendor 2 staff cannot INSERT/UPDATE/DELETE Vendor 1 catalog
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333302', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333302","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO public.menu_categories (vendor_id, name)
    VALUES ((SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'), 'Hijacked Category')$$,
  '42501',
  NULL,
  'second vendor staff cannot INSERT menu_categories for first vendor'
);

SELECT throws_ok(
  $$INSERT INTO public.menu_items (vendor_id, name, price_pesewas)
    VALUES ((SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'), 'Hijacked Item', 100)$$,
  '42501',
  NULL,
  'second vendor staff cannot INSERT menu_items for first vendor'
);

SELECT throws_ok(
  $$INSERT INTO public.item_option_groups (menu_item_id, name)
    VALUES (
      (SELECT mi.id FROM public.menu_items AS mi JOIN public.vendors AS v ON v.id = mi.vendor_id WHERE v.slug = 'test-cat-vendor-1' AND mi.name = 'Jollof Rice'),
      'Hijacked Group'
    )$$,
  '42501',
  NULL,
  'second vendor staff cannot INSERT item_option_groups for first vendor'
);

SELECT throws_ok(
  $$INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas)
    VALUES (
      (SELECT iog.id
       FROM public.item_option_groups AS iog
       JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
       JOIN public.vendors AS v ON v.id = mi.vendor_id
       WHERE v.slug = 'test-cat-vendor-1' AND iog.name = 'Choose Protein'),
      'Hijacked Option',
      0
    )$$,
  '42501',
  NULL,
  'second vendor staff cannot INSERT item_options for first vendor'
);

UPDATE public.menu_categories
SET name = 'Tampered Category'
WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1');

UPDATE public.menu_items
SET price_pesewas = 1
WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1');

UPDATE public.item_option_groups
SET name = 'Tampered Group'
WHERE menu_item_id IN (
  SELECT mi.id FROM public.menu_items AS mi
  JOIN public.vendors AS v ON v.id = mi.vendor_id
  WHERE v.slug = 'test-cat-vendor-1'
);

UPDATE public.item_options
SET price_delta_pesewas = 1
WHERE option_group_id IN (
  SELECT iog.id
  FROM public.item_option_groups AS iog
  JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
  JOIN public.vendors AS v ON v.id = mi.vendor_id
  WHERE v.slug = 'test-cat-vendor-1'
);

DELETE FROM public.item_options
WHERE option_group_id IN (
  SELECT iog.id
  FROM public.item_option_groups AS iog
  JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
  JOIN public.vendors AS v ON v.id = mi.vendor_id
  WHERE v.slug = 'test-cat-vendor-1'
);

DELETE FROM public.item_option_groups
WHERE menu_item_id IN (
  SELECT mi.id FROM public.menu_items AS mi
  JOIN public.vendors AS v ON v.id = mi.vendor_id
  WHERE v.slug = 'test-cat-vendor-1'
);

DELETE FROM public.menu_items
WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1');

DELETE FROM public.menu_categories
WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1');

RESET ROLE;

SELECT is(
  (SELECT mc.name FROM public.menu_categories AS mc JOIN public.vendors AS v ON v.id = mc.vendor_id WHERE v.slug = 'test-cat-vendor-1'),
  'Main Dishes',
  'second vendor staff UPDATE on first vendor menu_categories has no effect'
);

SELECT is(
  (SELECT mi.price_pesewas FROM public.menu_items AS mi JOIN public.vendors AS v ON v.id = mi.vendor_id WHERE v.slug = 'test-cat-vendor-1'),
  3500,
  'second vendor staff UPDATE on first vendor menu_items has no effect'
);

SELECT is(
  (SELECT iog.name
   FROM public.item_option_groups AS iog
   JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
   JOIN public.vendors AS v ON v.id = mi.vendor_id
   WHERE v.slug = 'test-cat-vendor-1'),
  'Choose Protein',
  'second vendor staff UPDATE on first vendor item_option_groups has no effect'
);

SELECT is(
  (SELECT io.price_delta_pesewas
   FROM public.item_options AS io
   JOIN public.item_option_groups AS iog ON iog.id = io.option_group_id
   JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
   JOIN public.vendors AS v ON v.id = mi.vendor_id
   WHERE v.slug = 'test-cat-vendor-1'),
  1000,
  'second vendor staff UPDATE on first vendor item_options has no effect'
);

SELECT is(
  (SELECT count(*)::int FROM public.menu_categories AS mc JOIN public.vendors AS v ON v.id = mc.vendor_id WHERE v.slug = 'test-cat-vendor-1'),
  1,
  'second vendor staff cannot DELETE first vendor menu_categories'
);

SELECT is(
  (SELECT count(*)::int FROM public.menu_items AS mi JOIN public.vendors AS v ON v.id = mi.vendor_id WHERE v.slug = 'test-cat-vendor-1'),
  1,
  'second vendor staff cannot DELETE first vendor menu_items'
);

SELECT is(
  (SELECT count(*)::int
   FROM public.item_option_groups AS iog
   JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
   JOIN public.vendors AS v ON v.id = mi.vendor_id
   WHERE v.slug = 'test-cat-vendor-1'),
  1,
  'second vendor staff cannot DELETE first vendor item_option_groups'
);

SELECT is(
  (SELECT count(*)::int
   FROM public.item_options AS io
   JOIN public.item_option_groups AS iog ON iog.id = io.option_group_id
   JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
   JOIN public.vendors AS v ON v.id = mi.vendor_id
   WHERE v.slug = 'test-cat-vendor-1'),
  1,
  'second vendor staff cannot DELETE first vendor item_options'
);

-- 43-44: Inactive approved vendor catalog is hidden from anon and customers
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333302', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333302","role":"authenticated"}', true);

INSERT INTO public.menu_categories (vendor_id, name)
VALUES ((SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-2'), 'Swallow');

INSERT INTO public.menu_items (vendor_id, category_id, name, price_pesewas)
VALUES (
  (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-2'),
  (SELECT mc.id FROM public.menu_categories AS mc JOIN public.vendors AS v ON v.id = mc.vendor_id WHERE v.slug = 'test-cat-vendor-2' AND mc.name = 'Swallow'),
  'Banku & Tilapia',
  4500
);

INSERT INTO public.item_option_groups (menu_item_id, name)
VALUES (
  (SELECT mi.id FROM public.menu_items AS mi JOIN public.vendors AS v ON v.id = mi.vendor_id WHERE v.slug = 'test-cat-vendor-2' AND mi.name = 'Banku & Tilapia'),
  'Soup Choice'
);

RESET ROLE;

UPDATE public.vendors
SET is_active = false
WHERE slug = 'test-cat-vendor-2';

SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);

SELECT is(
  (SELECT count(*)::int FROM public.menu_items WHERE name = 'Banku & Tilapia'),
  0,
  'anon cannot SELECT menu_items of inactive approved vendor'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333303', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333303","role":"authenticated"}', true);

SELECT is(
  (SELECT count(*)::int FROM public.menu_items WHERE name = 'Banku & Tilapia'),
  0,
  'customer cannot SELECT menu_items of inactive approved vendor'
);

-- 45-51: Customer favorites RLS
SELECT lives_ok(
  $$INSERT INTO public.favorites (customer_id, vendor_id)
    VALUES ('33333333-3333-3333-3333-333333333303', (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'))$$,
  'customer can INSERT own favorite'
);

SELECT is(
  (SELECT count(*)::int FROM public.favorites WHERE customer_id = '33333333-3333-3333-3333-333333333303'),
  1,
  'customer can SELECT own favorite'
);

RESET ROLE;

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333304', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333304","role":"authenticated"}', true);

SELECT throws_ok(
  $$INSERT INTO public.favorites (customer_id, vendor_id)
    VALUES ('33333333-3333-3333-3333-333333333303', (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'))$$,
  '42501',
  NULL,
  'customer cannot INSERT favorite for another customer'
);

SELECT is(
  (SELECT count(*)::int FROM public.favorites WHERE customer_id = '33333333-3333-3333-3333-333333333303'),
  0,
  'customer cannot SELECT another customer favorites'
);

DELETE FROM public.favorites
WHERE customer_id = '33333333-3333-3333-3333-333333333303';

RESET ROLE;

SELECT is(
  (SELECT count(*)::int FROM public.favorites WHERE customer_id = '33333333-3333-3333-3333-333333333303'),
  1,
  'customer cannot DELETE another customer favorite'
);

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333303', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333303","role":"authenticated"}', true);

SELECT lives_ok(
  $$DELETE FROM public.favorites
    WHERE customer_id = '33333333-3333-3333-3333-333333333303'
      AND vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1')$$,
  'customer can DELETE own favorite'
);

RESET ROLE;

SET LOCAL ROLE anon;
SELECT set_config('request.jwt.claim.sub', '', true);
SELECT set_config('request.jwt.claims', '', true);

SELECT throws_ok(
  $$INSERT INTO public.favorites (customer_id, vendor_id)
    VALUES ('33333333-3333-3333-3333-333333333303', (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1'))$$,
  '42501',
  NULL,
  'anon cannot INSERT into favorites'
);

RESET ROLE;

-- 52-55: Vendor 1 owner can update own menu item, and cannot cross-vendor reassign category_id / menu_item_id / option_group_id
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333301', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333301","role":"authenticated"}', true);

SELECT lives_ok(
  $$UPDATE public.menu_items
    SET price_pesewas = 3800
    WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1')
      AND name = 'Jollof Rice'$$,
  'vendor staff can UPDATE own menu_items'
);

RESET ROLE;

-- Temporarily re-activate Vendor 2 so Vendor 1 can even resolve Vendor 2's IDs under SELECT RLS
UPDATE public.vendors
SET is_active = true
WHERE slug = 'test-cat-vendor-2';

SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333301', true);
SELECT set_config('request.jwt.claims', '{"sub":"33333333-3333-3333-3333-333333333301","role":"authenticated"}', true);

SELECT throws_ok(
  $$UPDATE public.menu_items
    SET category_id = (
      SELECT mc.id FROM public.menu_categories AS mc
      JOIN public.vendors AS v ON v.id = mc.vendor_id
      WHERE v.slug = 'test-cat-vendor-2' AND mc.name = 'Swallow'
    )
    WHERE vendor_id = (SELECT id FROM public.vendors WHERE slug = 'test-cat-vendor-1')
      AND name = 'Jollof Rice'$$,
  '42501',
  NULL,
  'vendor staff cannot reassign own menu_items.category_id to another vendor category'
);

SELECT throws_ok(
  $$UPDATE public.item_option_groups
    SET menu_item_id = (
      SELECT mi.id FROM public.menu_items AS mi
      JOIN public.vendors AS v ON v.id = mi.vendor_id
      WHERE v.slug = 'test-cat-vendor-2' AND mi.name = 'Banku & Tilapia'
    )
    WHERE name = 'Choose Protein'
      AND menu_item_id = (
        SELECT mi.id FROM public.menu_items AS mi
        JOIN public.vendors AS v ON v.id = mi.vendor_id
        WHERE v.slug = 'test-cat-vendor-1' AND mi.name = 'Jollof Rice'
      )$$,
  '42501',
  NULL,
  'vendor staff cannot reassign own item_option_groups.menu_item_id to another vendor item'
);

SELECT throws_ok(
  $$UPDATE public.item_options
    SET option_group_id = (
      SELECT iog.id FROM public.item_option_groups AS iog
      JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
      JOIN public.vendors AS v ON v.id = mi.vendor_id
      WHERE v.slug = 'test-cat-vendor-2' AND iog.name = 'Soup Choice'
    )
    WHERE name = 'Grilled Chicken'
      AND option_group_id = (
        SELECT iog.id FROM public.item_option_groups AS iog
        JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
        JOIN public.vendors AS v ON v.id = mi.vendor_id
        WHERE v.slug = 'test-cat-vendor-1' AND iog.name = 'Choose Protein'
      )$$,
  '42501',
  NULL,
  'vendor staff cannot reassign own item_options.option_group_id to another vendor option group'
);

RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
