-- =============================================================================
-- ChowDash Local Development & Placeholder Seed Data
-- =============================================================================
-- WARNING — REPLACEABLE PLACEHOLDER CAMPUS DATA:
--   The campus_locations rows below are PLACEHOLDERS for Academic City
--   University (Haatso, Accra, Ghana) and its environs. Replace them with the
--   verified list of campus hostels, halls, gates, and landmarks before
--   production launch.
--
-- LOCAL DEV ACCOUNTS (Phase 1 Email/Password Auth — Password: Password123!):
--   1. customer@chowdash.local  (role: customer)
--   2. vendor@chowdash.local    (role: vendor — owner of all 3 sample stores)
--   3. rider@chowdash.local     (role: rider  — approved & online)
--   4. admin@chowdash.local     (role: admin)
--
-- CURRENCY:
--   All monetary values are integer pesewas in GHS (100 pesewas = GH₵ 1.00).
-- =============================================================================

BEGIN;

-- -----------------------------------------------------------------------------
-- 1. Academic City University Placeholder Campus Locations
--    (Mapped across default delivery_zones: on_campus, near_environs, outer_environs)
-- -----------------------------------------------------------------------------
INSERT INTO public.campus_locations (
  zone_id, name, location_type, landmark_notes, lat, lng, is_active, sort_order
)
SELECT
  dz.id,
  v.name,
  v.location_type,
  v.landmark_notes,
  v.lat,
  v.lng,
  true,
  v.sort_order
FROM (
  VALUES
    -- on_campus (500 pesewas / GH₵ 5.00)
    ('on_campus', 'Academic City Main Gate (Placeholder)', 'gate', 'Security post at main campus entrance, Haatso', 5.6769, -0.2072, 1),
    ('on_campus', 'Founder''s Hall (Placeholder)', 'hall', 'Central on-campus residence hall lobby', 5.6773, -0.2068, 2),
    ('on_campus', 'On-Campus Hostel Block A (Placeholder)', 'hostel', 'Student hostel block A behind main quad', 5.6776, -0.2064, 3),
    ('on_campus', 'On-Campus Hostel Block B (Placeholder)', 'hostel', 'Student hostel block B near sports court', 5.6779, -0.2061, 4),
    ('on_campus', 'Engineering & Innovation Block (Placeholder)', 'academic_block', 'Ground floor foyer near lecture rooms', 5.6771, -0.2075, 5),
    ('on_campus', 'Campus Library & Commons (Placeholder)', 'landmark', 'Main entrance steps facing courtyard', 5.6774, -0.2071, 6),

    -- near_environs (1000 pesewas / GH₵ 10.00)
    ('near_environs', 'Haatso-Agbogba Junction Hostel (Placeholder)', 'hostel', 'Off-campus student hostel 5 mins from main gate', 5.6735, -0.2045, 7),
    ('near_environs', 'Westlands Gate Annex (Placeholder)', 'gate', 'Side access road towards Westlands / Haatso', 5.6748, -0.2102, 8),
    ('near_environs', 'Haatso Market Taxi Rank (Placeholder)', 'landmark', 'Main Haatso junction drop-off point', 5.6695, -0.2058, 9),

    -- outer_environs (1500 pesewas / GH₵ 15.00)
    ('outer_environs', 'Atomic Junction Environs (Placeholder)', 'landmark', 'Outer perimeter near Atomic Roundabout', 5.6642, -0.2098, 10),
    ('outer_environs', 'Kwabenya Road Student Lodge (Placeholder)', 'hostel', 'Outer environs off-campus student lodge', 5.6852, -0.2154, 11),
    ('outer_environs', 'Madina-Haatso Link Road (Placeholder)', 'landmark', 'Outer environs junction near filling station', 5.6710, -0.1945, 12)
) AS v(zone_code, name, location_type, landmark_notes, lat, lng, sort_order)
JOIN public.delivery_zones AS dz ON dz.code = v.zone_code
ON CONFLICT (name) DO NOTHING;

-- -----------------------------------------------------------------------------
-- 2. Local Dev Auth Users, Identities, Profiles & Approved Rider
-- -----------------------------------------------------------------------------
INSERT INTO auth.users (
  id,
  instance_id,
  aud,
  role,
  email,
  encrypted_password,
  email_confirmed_at,
  confirmation_token,
  recovery_token,
  email_change_token_new,
  email_change,
  raw_app_meta_data,
  raw_user_meta_data,
  created_at,
  updated_at
)
VALUES
  (
    '00000000-0000-4000-a000-000000000001'::uuid,
    '00000000-0000-0000-0000-000000000000'::uuid,
    'authenticated',
    'authenticated',
    'customer@chowdash.local',
    extensions.crypt('Password123!', extensions.gen_salt('bf')),
    now(),
    '',
    '',
    '',
    '',
    '{"provider":"email","providers":["email"]}'::jsonb,
    '{"full_name":"Kwame Mensah","phone":"+233240000001"}'::jsonb,
    now(),
    now()
  ),
  (
    '00000000-0000-4000-a000-000000000002'::uuid,
    '00000000-0000-0000-0000-000000000000'::uuid,
    'authenticated',
    'authenticated',
    'vendor@chowdash.local',
    extensions.crypt('Password123!', extensions.gen_salt('bf')),
    now(),
    '',
    '',
    '',
    '',
    '{"provider":"email","providers":["email"]}'::jsonb,
    '{"full_name":"Efua Boateng","phone":"+233240000002"}'::jsonb,
    now(),
    now()
  ),
  (
    '00000000-0000-4000-a000-000000000003'::uuid,
    '00000000-0000-0000-0000-000000000000'::uuid,
    'authenticated',
    'authenticated',
    'rider@chowdash.local',
    extensions.crypt('Password123!', extensions.gen_salt('bf')),
    now(),
    '',
    '',
    '',
    '',
    '{"provider":"email","providers":["email"]}'::jsonb,
    '{"full_name":"Kojo Boateng","phone":"+233240000003"}'::jsonb,
    now(),
    now()
  ),
  (
    '00000000-0000-4000-a000-000000000004'::uuid,
    '00000000-0000-0000-0000-000000000000'::uuid,
    'authenticated',
    'authenticated',
    'admin@chowdash.local',
    extensions.crypt('Password123!', extensions.gen_salt('bf')),
    now(),
    '',
    '',
    '',
    '',
    '{"provider":"email","providers":["email"]}'::jsonb,
    '{"full_name":"ChowDash Admin","phone":"+233240000004"}'::jsonb,
    now(),
    now()
  )
ON CONFLICT (id) DO NOTHING;

INSERT INTO auth.identities (
  id,
  user_id,
  identity_data,
  provider,
  provider_id,
  last_sign_in_at,
  created_at,
  updated_at
)
SELECT
  u.id,
  u.id,
  jsonb_build_object(
    'sub', u.id::text,
    'email', u.email,
    'email_verified', true,
    'phone_verified', false
  ),
  'email',
  u.id::text,
  now(),
  now(),
  now()
FROM auth.users AS u
WHERE u.id IN (
  '00000000-0000-4000-a000-000000000001'::uuid,
  '00000000-0000-4000-a000-000000000002'::uuid,
  '00000000-0000-4000-a000-000000000003'::uuid,
  '00000000-0000-4000-a000-000000000004'::uuid
)
ON CONFLICT (provider_id, provider) DO NOTHING;

-- private.handle_new_user() creates profiles with role = 'customer'.
-- Update roles, phone numbers, and customer default campus location as postgres.
UPDATE public.profiles
SET
  full_name = 'Kwame Mensah',
  phone = '+233240000001',
  role = 'customer',
  default_location_id = (
    SELECT id FROM public.campus_locations
    WHERE name = 'On-Campus Hostel Block A (Placeholder)'
    LIMIT 1
  ),
  is_active = true
WHERE id = '00000000-0000-4000-a000-000000000001'::uuid;

UPDATE public.profiles
SET
  full_name = 'Efua Boateng',
  phone = '+233240000002',
  role = 'vendor',
  is_active = true
WHERE id = '00000000-0000-4000-a000-000000000002'::uuid;

UPDATE public.profiles
SET
  full_name = 'Kojo Boateng',
  phone = '+233240000003',
  role = 'rider',
  is_active = true
WHERE id = '00000000-0000-4000-a000-000000000003'::uuid;

UPDATE public.profiles
SET
  full_name = 'ChowDash Admin',
  phone = '+233240000004',
  role = 'admin',
  is_active = true
WHERE id = '00000000-0000-4000-a000-000000000004'::uuid;

INSERT INTO public.rider_profiles (
  user_id,
  vehicle_type,
  plate_number,
  approval_status,
  is_approved,
  reviewed_by,
  reviewed_at,
  is_online,
  current_lat,
  current_lng,
  last_location_at,
  cash_on_hand_pesewas
)
VALUES (
  '00000000-0000-4000-a000-000000000003'::uuid,
  'motorbike',
  'M-24-GR-104',
  'approved',
  true,
  '00000000-0000-4000-a000-000000000004'::uuid,
  now(),
  true,
  5.6769,
  -0.2072,
  now(),
  0
)
ON CONFLICT (user_id) DO NOTHING;

-- -----------------------------------------------------------------------------
-- 3. Sample Stores, Categories, Dishes (Pesewas) & Option Groups
-- -----------------------------------------------------------------------------
DO $$
DECLARE
  v_admin_id uuid := '00000000-0000-4000-a000-000000000004'::uuid;
  v_vendor_owner_id uuid := '00000000-0000-4000-a000-000000000002'::uuid;
  v_loc_main_gate bigint;
  v_loc_commons bigint;
  v_loc_haatso bigint;

  v_mama_id bigint;
  v_grill_id bigint;
  v_sweet_id bigint;

  v_cat_id bigint;
  v_item_id bigint;
  v_grp_id bigint;
BEGIN
  SELECT id INTO v_loc_main_gate
  FROM public.campus_locations
  WHERE name = 'Academic City Main Gate (Placeholder)'
  LIMIT 1;

  SELECT id INTO v_loc_commons
  FROM public.campus_locations
  WHERE name = 'Campus Library & Commons (Placeholder)'
  LIMIT 1;

  SELECT id INTO v_loc_haatso
  FROM public.campus_locations
  WHERE name = 'Haatso-Agbogba Junction Hostel (Placeholder)'
  LIMIT 1;

  -- ===========================================================================
  -- Store 1: Mama Efua's Kitchen
  -- ===========================================================================
  SELECT id INTO v_mama_id
  FROM public.vendors
  WHERE slug = 'mama-efuas-kitchen';

  IF v_mama_id IS NULL THEN
    INSERT INTO public.vendors (
      name, slug, description, category_tags, campus_location_id, address_notes,
      lat, lng, min_order_pesewas, prep_time_min, prep_time_max,
      approval_status, reviewed_by, reviewed_at, is_featured, is_open, is_active,
      rating_avg, rating_count
    )
    VALUES (
      'Mama Efua''s Kitchen',
      'mama-efuas-kitchen',
      'Homestyle Ghanaian Jollof, Waakye, fried rice, and grilled specialties prepared fresh for campus.',
      ARRAY['Popular', 'Rice', 'Chicken', 'Drinks'],
      v_loc_commons,
      'Campus Kitchen Pavilion Stall 1 (Placeholder)',
      5.6774,
      -0.2071,
      2000,
      15,
      25,
      'approved',
      v_admin_id,
      now(),
      true,
      true,
      true,
      4.80,
      42
    )
    RETURNING id INTO v_mama_id;

    INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
    VALUES (v_mama_id, v_vendor_owner_id, 'owner')
    ON CONFLICT (vendor_id, user_id) DO NOTHING;

    -- Category: Popular
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_mama_id, 'Popular', 1, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_mama_id, v_cat_id,
      'Banku & grilled tilapia',
      'Two balls of hot banku served with charcoal-grilled tilapia, green pepper sauce, and shito.',
      4500, true, true, 1
    )
    RETURNING id INTO v_item_id;

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Extras', false, 0, 2, 1)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Extra Banku Ball', 500, false, true, 1),
      (v_grp_id, 'Extra Shito', 200, false, true, 2),
      (v_grp_id, 'Sliced Avocado', 400, false, true, 3);

    -- Category: Rice
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_mama_id, 'Rice', 2, true)
    RETURNING id INTO v_cat_id;

    -- Dish: Jollof with chicken (3500 pesewas)
    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_mama_id, v_cat_id,
      'Jollof with chicken',
      'Smoky party-style Ghanaian Jollof rice served with seasoned chicken, shito, and coleslaw.',
      3500, true, true, 1
    )
    RETURNING id INTO v_item_id;

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Choose your protein', true, 1, 1, 1)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Grilled Chicken', 0, true, true, 1),
      (v_grp_id, 'Fried Chicken', 300, false, true, 2),
      (v_grp_id, 'Spicy Beef', 500, false, true, 3);

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Extras', false, 0, 2, 2)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Fried Plantain (Kelewele)', 500, false, true, 1),
      (v_grp_id, 'Boiled Egg', 400, false, true, 2),
      (v_grp_id, 'Extra Shito', 200, false, true, 3),
      (v_grp_id, 'Coleslaw', 400, false, true, 4);

    -- Dish: Waakye (2500 pesewas)
    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_mama_id, v_cat_id,
      'Waakye',
      'Leaf-infused rice and black-eyed peas with gari, spaghetti, wele, and signature shito.',
      2500, true, true, 2
    )
    RETURNING id INTO v_item_id;

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Choose your protein', true, 1, 1, 1)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Stewed Beef', 0, true, true, 1),
      (v_grp_id, 'Fried Fish', 500, false, true, 2),
      (v_grp_id, 'Grilled Chicken', 600, false, true, 3);

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Extras', false, 0, 2, 2)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Boiled Egg', 400, false, true, 1),
      (v_grp_id, 'Fried Plantain', 500, false, true, 2),
      (v_grp_id, 'Extra Wele', 500, false, true, 3);

    -- Dish: Fried rice with beef (4000 pesewas)
    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_mama_id, v_cat_id,
      'Fried rice with beef',
      'Wok-tossed vegetable fried rice paired with tender peppered beef strips and spicy sauce.',
      4000, true, true, 3
    )
    RETURNING id INTO v_item_id;

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Choose your protein', true, 1, 1, 1)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Peppered Beef', 0, true, true, 1),
      (v_grp_id, 'Grilled Chicken', 0, false, true, 2),
      (v_grp_id, 'Beef & Chicken Combo', 1000, false, true, 3);

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Extras', false, 0, 2, 2)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Fried Plantain', 500, false, true, 1),
      (v_grp_id, 'Coleslaw', 400, false, true, 2);

    -- Category: Chicken
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_mama_id, 'Chicken', 3, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_mama_id, v_cat_id,
      'Spicy grilled chicken quarter',
      'Marinated quarter chicken flame-grilled with suya spice and served with yam chips.',
      3000, false, true, 1
    );

    -- Category: Drinks
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_mama_id, 'Drinks', 4, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_mama_id, v_cat_id,
      'Chilled Sobolo (500ml)',
      'Freshly brewed hibiscus drink spiced with ginger, cloves, and pineapple.',
      800, false, true, 1
    );
  END IF;

  -- ===========================================================================
  -- Store 2: Campus Grill
  -- ===========================================================================
  SELECT id INTO v_grill_id
  FROM public.vendors
  WHERE slug = 'campus-grill';

  IF v_grill_id IS NULL THEN
    INSERT INTO public.vendors (
      name, slug, description, category_tags, campus_location_id, address_notes,
      lat, lng, min_order_pesewas, prep_time_min, prep_time_max,
      approval_status, reviewed_by, reviewed_at, is_featured, is_open, is_active,
      rating_avg, rating_count
    )
    VALUES (
      'Campus Grill',
      'campus-grill',
      'Flame-grilled chicken, loaded shawarmas, burgers, and crispy yam chips right by the main gate.',
      ARRAY['Popular', 'Chicken', 'Snacks', 'Drinks'],
      v_loc_main_gate,
      'Main Gate Food Court Container 3 (Placeholder)',
      5.6769,
      -0.2072,
      2000,
      12,
      22,
      'approved',
      v_admin_id,
      now(),
      true,
      true,
      true,
      4.65,
      29
    )
    RETURNING id INTO v_grill_id;

    INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
    VALUES (v_grill_id, v_vendor_owner_id, 'owner')
    ON CONFLICT (vendor_id, user_id) DO NOTHING;

    -- Category: Popular
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_grill_id, 'Popular', 1, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_grill_id, v_cat_id,
      'Double Smash Burger & Fries',
      'Two seared beef patties with cheddar, house burger sauce, pickles, and salted fries.',
      4200, true, true, 1
    )
    RETURNING id INTO v_item_id;

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Extras', false, 0, 2, 1)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Extra Cheddar', 500, false, true, 1),
      (v_grp_id, 'Crispy Bacon', 700, false, true, 2),
      (v_grp_id, 'Garlic Mayo Dip', 200, false, true, 3);

    -- Category: Chicken
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_grill_id, 'Chicken', 2, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_grill_id, v_cat_id,
      'Charcoal Grilled Chicken & Fries',
      'Half chicken glazed in smoky peri-peri sauce with crispy potato fries.',
      3800, true, true, 1
    )
    RETURNING id INTO v_item_id;

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Choose your protein', true, 1, 1, 1)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Mild Peri-Peri Chicken', 0, true, true, 1),
      (v_grp_id, 'Hot Suya Chicken', 0, false, true, 2),
      (v_grp_id, 'BBQ Honey Chicken', 200, false, true, 3);

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_grill_id, v_cat_id,
      'Spicy Chicken Wings (6 pcs)',
      'Six crispy wings tossed in sweet chili or peppered suya glaze.',
      3200, false, true, 2
    );

    -- Category: Snacks
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_grill_id, 'Snacks', 3, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_grill_id, v_cat_id,
      'Loaded Campus Shawarma',
      'Warm flatbread wrap stuffed with roasted meat, crunchy cabbage, fries, and garlic sauce.',
      2800, true, true, 1
    )
    RETURNING id INTO v_item_id;

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Choose your protein', true, 1, 1, 1)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Spiced Chicken', 0, true, true, 1),
      (v_grp_id, 'Grilled Beef', 400, false, true, 2),
      (v_grp_id, 'Mixed Chicken & Beef', 600, false, true, 3);

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Extras', false, 0, 2, 2)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Extra Cheese', 500, false, true, 1),
      (v_grp_id, 'Frankfurter Sausage', 400, false, true, 2),
      (v_grp_id, 'Extra Garlic Sauce', 200, false, true, 3);

    -- Category: Drinks
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_grill_id, 'Drinks', 4, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_grill_id, v_cat_id,
      'Fresh Pineapple Juice (500ml)',
      'Cold-pressed sweet Aburi pineapple juice with a hint of ginger.',
      1000, false, true, 1
    );
  END IF;

  -- ===========================================================================
  -- Store 3: Sweet Corner
  -- ===========================================================================
  SELECT id INTO v_sweet_id
  FROM public.vendors
  WHERE slug = 'sweet-corner';

  IF v_sweet_id IS NULL THEN
    INSERT INTO public.vendors (
      name, slug, description, category_tags, campus_location_id, address_notes,
      lat, lng, min_order_pesewas, prep_time_min, prep_time_max,
      approval_status, reviewed_by, reviewed_at, is_featured, is_open, is_active,
      rating_avg, rating_count
    )
    VALUES (
      'Sweet Corner',
      'sweet-corner',
      'Fresh pastries, bofrot combos, savory pies, and cold shakes for quick study breaks.',
      ARRAY['Popular', 'Snacks', 'Drinks'],
      v_loc_haatso,
      'Haatso Junction Snack Kiosk (Placeholder)',
      5.6735,
      -0.2045,
      1000,
      10,
      18,
      'approved',
      v_admin_id,
      now(),
      false,
      true,
      true,
      4.70,
      18
    )
    RETURNING id INTO v_sweet_id;

    INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
    VALUES (v_sweet_id, v_vendor_owner_id, 'owner')
    ON CONFLICT (vendor_id, user_id) DO NOTHING;

    -- Category: Popular
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_sweet_id, 'Popular', 1, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES (
      v_sweet_id, v_cat_id,
      'Bofrot & Hausa Koko Combo',
      'Five warm golden puff-puffs paired with spiced millet porridge and roasted groundnuts.',
      1500, true, true, 1
    )
    RETURNING id INTO v_item_id;

    INSERT INTO public.item_option_groups (menu_item_id, name, is_required, min_select, max_select, sort_order)
    VALUES (v_item_id, 'Extras', false, 0, 2, 1)
    RETURNING id INTO v_grp_id;

    INSERT INTO public.item_options (option_group_id, name, price_delta_pesewas, is_default, is_available, sort_order)
    VALUES
      (v_grp_id, 'Evaporated Milk', 300, false, true, 1),
      (v_grp_id, 'Extra Bofrot (3 pcs)', 500, false, true, 2),
      (v_grp_id, 'Extra Groundnuts', 200, false, true, 3);

    -- Category: Snacks
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_sweet_id, 'Snacks', 2, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES
      (
        v_sweet_id, v_cat_id,
        'Flaky Beef Meat Pie (2 pcs)',
        'Two oven-baked shortcrust pastries filled with seasoned minced beef and vegetables.',
        1800, true, true, 1
      ),
      (
        v_sweet_id, v_cat_id,
        'Crispy Plantain Chips & Groundnuts',
        'Crunchy lightly salted plantain chips paired with roasted peanuts.',
        1200, false, true, 2
      );

    -- Category: Drinks
    INSERT INTO public.menu_categories (vendor_id, name, sort_order, is_active)
    VALUES (v_sweet_id, 'Drinks', 3, true)
    RETURNING id INTO v_cat_id;

    INSERT INTO public.menu_items (
      vendor_id, category_id, name, description, price_pesewas, is_popular, is_available, sort_order
    )
    VALUES
      (
        v_sweet_id, v_cat_id,
        'Iced Milo Shake (400ml)',
        'Thick chilled chocolate malt shake topped with extra Milo powder.',
        1500, true, true, 1
      ),
      (
        v_sweet_id, v_cat_id,
        'Bottled Mineral Water (750ml)',
        'Chilled purified still water.',
        400, false, true, 2
      );
  END IF;
END $$;

COMMIT;
