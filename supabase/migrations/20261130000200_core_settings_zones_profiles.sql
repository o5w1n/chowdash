-- Core platform settings, delivery zones, campus locations, profiles,
-- private role helpers, and RLS isolation policies.

-- Allow authenticated callers to resolve private helper functions in RLS/triggers
-- while keeping anon and PUBLIC blocked.
GRANT USAGE ON SCHEMA private TO authenticated;

-- 1. Platform Settings (singleton row id = 1)
CREATE TABLE public.platform_settings (
  id integer PRIMARY KEY DEFAULT 1 CHECK (id = 1),
  default_commission_bps integer NOT NULL DEFAULT 1500 CHECK (default_commission_bps >= 0 AND default_commission_bps <= 10000),
  service_fee_pesewas integer NOT NULL DEFAULT 200 CHECK (service_fee_pesewas >= 0),
  rider_pay_share_bps integer NOT NULL DEFAULT 8000 CHECK (rider_pay_share_bps >= 0 AND rider_pay_share_bps <= 10000),
  max_cod_order_pesewas integer NOT NULL DEFAULT 10000 CHECK (max_cod_order_pesewas >= 0),
  rider_cash_limit_pesewas integer NOT NULL DEFAULT 30000 CHECK (rider_cash_limit_pesewas >= 0),
  currency text NOT NULL DEFAULT 'GHS' CHECK (currency = 'GHS'),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER set_platform_settings_updated_at
  BEFORE UPDATE ON public.platform_settings
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

INSERT INTO public.platform_settings (id)
VALUES (1)
ON CONFLICT (id) DO NOTHING;

-- 2. Delivery Zones
CREATE TABLE public.delivery_zones (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  code text NOT NULL UNIQUE,
  name text NOT NULL,
  delivery_fee_pesewas integer NOT NULL CHECK (delivery_fee_pesewas >= 0),
  sort_order integer NOT NULL DEFAULT 0,
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER set_delivery_zones_updated_at
  BEFORE UPDATE ON public.delivery_zones
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

INSERT INTO public.delivery_zones (code, name, delivery_fee_pesewas, sort_order, is_active)
VALUES
  ('on_campus', 'On-Campus Hostels & Halls', 500, 1, true),
  ('near_environs', 'Near Environs / Gates', 1000, 2, true),
  ('outer_environs', 'Outer Environs', 1500, 3, true)
ON CONFLICT (code) DO NOTHING;

-- 3. Campus Locations
CREATE TABLE public.campus_locations (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  zone_id bigint NOT NULL REFERENCES public.delivery_zones(id) ON DELETE RESTRICT,
  name text NOT NULL UNIQUE,
  location_type text NOT NULL CHECK (location_type IN ('hostel', 'hall', 'gate', 'academic_block', 'landmark')),
  landmark_notes text,
  lat double precision,
  lng double precision,
  is_active boolean NOT NULL DEFAULT true,
  sort_order integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX campus_locations_zone_id_idx ON public.campus_locations (zone_id);

CREATE TRIGGER set_campus_locations_updated_at
  BEFORE UPDATE ON public.campus_locations
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

-- 4. Profiles
CREATE TABLE public.profiles (
  id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  full_name text,
  phone text,
  avatar_url text,
  role text NOT NULL DEFAULT 'customer' CHECK (role IN ('customer', 'vendor', 'rider', 'admin')),
  default_location_id bigint REFERENCES public.campus_locations(id) ON DELETE SET NULL,
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX profiles_default_location_id_idx ON public.profiles (default_location_id);

CREATE TRIGGER set_profiles_updated_at
  BEFORE UPDATE ON public.profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

-- 5. Private Role Helpers (SECURITY DEFINER, unexposed private schema)
CREATE OR REPLACE FUNCTION private.current_user_role()
RETURNS text
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT p.role
  FROM public.profiles AS p
  WHERE p.id = (SELECT auth.uid())
    AND p.is_active = true
  LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION private.is_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.profiles AS p
    WHERE p.id = (SELECT auth.uid())
      AND p.role = 'admin'
      AND p.is_active = true
  );
$$;

CREATE OR REPLACE FUNCTION private.is_approved_rider()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.profiles AS p
    WHERE p.id = (SELECT auth.uid())
      AND p.role = 'rider'
      AND p.is_active = true
  );
$$;

REVOKE ALL ON FUNCTION private.current_user_role() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.current_user_role() TO authenticated;

REVOKE ALL ON FUNCTION private.is_admin() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.is_admin() TO authenticated;

REVOKE ALL ON FUNCTION private.is_approved_rider() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.is_approved_rider() TO authenticated;

-- 6. Auto-provision profiles on auth.users signup (always forces role = 'customer')
CREATE OR REPLACE FUNCTION private.handle_new_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  INSERT INTO public.profiles (id, full_name, phone, role)
  VALUES (
    NEW.id,
    NULLIF(trim(COALESCE(NEW.raw_user_meta_data ->> 'full_name', '')), ''),
    NULLIF(trim(COALESCE(NEW.raw_user_meta_data ->> 'phone', '')), ''),
    'customer'
  )
  ON CONFLICT (id) DO NOTHING;
  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.handle_new_user() FROM PUBLIC, anon, authenticated;

CREATE TRIGGER on_auth_user_created
  AFTER INSERT ON auth.users
  FOR EACH ROW
  EXECUTE FUNCTION private.handle_new_user();

-- 7. Guard privileged profile columns against non-admin self-escalation
CREATE OR REPLACE FUNCTION private.guard_profile_columns()
RETURNS trigger
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  IF (NEW.role IS DISTINCT FROM OLD.role OR NEW.is_active IS DISTINCT FROM OLD.is_active) THEN
    IF current_user IN ('postgres', 'supabase_admin', 'service_role')
       OR COALESCE(current_setting('role', true), '') = 'service_role'
       OR private.is_admin() THEN
      RETURN NEW;
    END IF;
    RAISE EXCEPTION 'Only admins may modify role or is_active'
      USING ERRCODE = '42501';
  END IF;
  RETURN NEW;
END;
$$;

CREATE TRIGGER guard_profiles_privileged_columns
  BEFORE UPDATE ON public.profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.guard_profile_columns();

-- 8. Row-Level Security Policies
ALTER TABLE public.platform_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.delivery_zones ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.campus_locations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;

-- platform_settings: public read, admin update
CREATE POLICY "platform_settings_select_public"
  ON public.platform_settings
  FOR SELECT
  TO anon, authenticated
  USING (true);

CREATE POLICY "platform_settings_update_admin"
  ON public.platform_settings
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

-- delivery_zones: active public read, full admin CRUD
CREATE POLICY "delivery_zones_select_active"
  ON public.delivery_zones
  FOR SELECT
  TO anon, authenticated
  USING (is_active = true);

CREATE POLICY "delivery_zones_select_admin"
  ON public.delivery_zones
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "delivery_zones_insert_admin"
  ON public.delivery_zones
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "delivery_zones_update_admin"
  ON public.delivery_zones
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "delivery_zones_delete_admin"
  ON public.delivery_zones
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- campus_locations: active public read, full admin CRUD
CREATE POLICY "campus_locations_select_active"
  ON public.campus_locations
  FOR SELECT
  TO anon, authenticated
  USING (is_active = true);

CREATE POLICY "campus_locations_select_admin"
  ON public.campus_locations
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "campus_locations_insert_admin"
  ON public.campus_locations
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "campus_locations_update_admin"
  ON public.campus_locations
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "campus_locations_delete_admin"
  ON public.campus_locations
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- profiles: authenticated own select/update, admin select/update, no anon access
CREATE POLICY "profiles_select_own"
  ON public.profiles
  FOR SELECT
  TO authenticated
  USING (id = (SELECT auth.uid()));

CREATE POLICY "profiles_select_admin"
  ON public.profiles
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "profiles_update_own"
  ON public.profiles
  FOR UPDATE
  TO authenticated
  USING (id = (SELECT auth.uid()))
  WITH CHECK (id = (SELECT auth.uid()));

CREATE POLICY "profiles_update_admin"
  ON public.profiles
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());
