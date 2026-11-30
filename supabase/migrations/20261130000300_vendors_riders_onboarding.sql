-- Vendors, vendor staff, rider profiles, guard triggers, RLS policies,
-- private staff/rider helpers, and self-service onboarding / admin review RPCs.

-- 1. Vendors
CREATE TABLE public.vendors (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name text NOT NULL,
  slug text NOT NULL UNIQUE,
  description text,
  category_tags text[] NOT NULL DEFAULT '{}',
  cover_image_url text,
  logo_image_url text,
  campus_location_id bigint REFERENCES public.campus_locations(id) ON DELETE SET NULL,
  address_notes text,
  lat double precision,
  lng double precision,
  min_order_pesewas integer NOT NULL DEFAULT 0 CHECK (min_order_pesewas >= 0),
  prep_time_min integer NOT NULL DEFAULT 15 CHECK (prep_time_min >= 0),
  prep_time_max integer NOT NULL DEFAULT 30 CHECK (prep_time_max >= prep_time_min),
  commission_bps integer CHECK (commission_bps IS NULL OR (commission_bps >= 0 AND commission_bps <= 10000)),
  approval_status text NOT NULL DEFAULT 'pending' CHECK (approval_status IN ('pending', 'approved', 'rejected')),
  reviewed_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  reviewed_at timestamptz,
  rejection_reason text,
  is_featured boolean NOT NULL DEFAULT false,
  is_open boolean NOT NULL DEFAULT false,
  is_active boolean NOT NULL DEFAULT false,
  rating_avg numeric(3,2) NOT NULL DEFAULT 0 CHECK (rating_avg >= 0 AND rating_avg <= 5),
  rating_count integer NOT NULL DEFAULT 0 CHECK (rating_count >= 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX vendors_campus_location_id_idx ON public.vendors (campus_location_id);
CREATE INDEX vendors_reviewed_by_idx ON public.vendors (reviewed_by);
CREATE INDEX vendors_pending_approval_idx ON public.vendors (created_at) WHERE approval_status = 'pending';

CREATE TRIGGER set_vendors_updated_at
  BEFORE UPDATE ON public.vendors
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

-- 2. Vendor Staff
CREATE TABLE public.vendor_staff (
  vendor_id bigint NOT NULL REFERENCES public.vendors(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  staff_role text NOT NULL CHECK (staff_role IN ('owner', 'manager', 'staff')),
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (vendor_id, user_id)
);

CREATE INDEX vendor_staff_user_id_idx ON public.vendor_staff (user_id);

-- 3. Rider Profiles
CREATE TABLE public.rider_profiles (
  user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  vehicle_type text NOT NULL CHECK (vehicle_type IN ('motorbike', 'bicycle', 'foot', 'car')),
  plate_number text,
  approval_status text NOT NULL DEFAULT 'pending' CHECK (approval_status IN ('pending', 'approved', 'rejected')),
  is_approved boolean NOT NULL DEFAULT false,
  reviewed_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  reviewed_at timestamptz,
  rejection_reason text,
  is_online boolean NOT NULL DEFAULT false,
  current_lat double precision,
  current_lng double precision,
  last_location_at timestamptz,
  cash_on_hand_pesewas integer NOT NULL DEFAULT 0 CHECK (cash_on_hand_pesewas >= 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT rider_profiles_approved_status_chk CHECK (is_approved = (approval_status = 'approved')),
  CONSTRAINT rider_profiles_online_requires_approved_chk CHECK (NOT is_online OR is_approved)
);

CREATE INDEX rider_profiles_reviewed_by_idx ON public.rider_profiles (reviewed_by);
CREATE INDEX rider_profiles_pending_approval_idx ON public.rider_profiles (created_at) WHERE approval_status = 'pending';

CREATE TRIGGER set_rider_profiles_updated_at
  BEFORE UPDATE ON public.rider_profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

-- 4. Private Helper Functions (SECURITY DEFINER, unexposed private schema)
CREATE OR REPLACE FUNCTION private.is_vendor_staff(p_vendor_id bigint)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.vendor_staff AS vs
    JOIN public.profiles AS p ON p.id = vs.user_id
    WHERE vs.vendor_id = p_vendor_id
      AND vs.user_id = (SELECT auth.uid())
      AND p.is_active = true
  );
$$;

CREATE OR REPLACE FUNCTION private.is_vendor_owner(p_vendor_id bigint)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.vendor_staff AS vs
    JOIN public.profiles AS p ON p.id = vs.user_id
    WHERE vs.vendor_id = p_vendor_id
      AND vs.user_id = (SELECT auth.uid())
      AND vs.staff_role = 'owner'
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
    JOIN public.rider_profiles AS rp ON rp.user_id = p.id
    WHERE p.id = (SELECT auth.uid())
      AND p.role = 'rider'
      AND p.is_active = true
      AND rp.is_approved = true
      AND rp.approval_status = 'approved'
  );
$$;

REVOKE ALL ON FUNCTION private.is_vendor_staff(bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.is_vendor_staff(bigint) TO authenticated;

REVOKE ALL ON FUNCTION private.is_vendor_owner(bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.is_vendor_owner(bigint) TO authenticated;

REVOKE ALL ON FUNCTION private.is_approved_rider() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.is_approved_rider() TO authenticated;

-- 5. Guard Triggers on Protected Columns
CREATE OR REPLACE FUNCTION private.guard_vendor_columns()
RETURNS trigger
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  IF (
    NEW.approval_status IS DISTINCT FROM OLD.approval_status
    OR NEW.reviewed_by IS DISTINCT FROM OLD.reviewed_by
    OR NEW.reviewed_at IS DISTINCT FROM OLD.reviewed_at
    OR NEW.rejection_reason IS DISTINCT FROM OLD.rejection_reason
    OR NEW.commission_bps IS DISTINCT FROM OLD.commission_bps
    OR NEW.is_featured IS DISTINCT FROM OLD.is_featured
    OR NEW.is_active IS DISTINCT FROM OLD.is_active
    OR NEW.rating_avg IS DISTINCT FROM OLD.rating_avg
    OR NEW.rating_count IS DISTINCT FROM OLD.rating_count
  ) THEN
    IF current_user IN ('postgres', 'supabase_admin', 'service_role')
       OR COALESCE(current_setting('role', true), '') = 'service_role'
       OR private.is_admin() THEN
      RETURN NEW;
    END IF;
    RAISE EXCEPTION 'Only admins may modify protected vendor fields'
      USING ERRCODE = '42501';
  END IF;
  RETURN NEW;
END;
$$;

CREATE TRIGGER guard_vendors_privileged_columns
  BEFORE UPDATE ON public.vendors
  FOR EACH ROW
  EXECUTE FUNCTION private.guard_vendor_columns();

CREATE OR REPLACE FUNCTION private.guard_rider_profile_columns()
RETURNS trigger
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  IF NEW.is_online = true AND (NEW.is_approved = false OR NEW.approval_status <> 'approved') THEN
    RAISE EXCEPTION 'Unapproved riders cannot go online'
      USING ERRCODE = '42501';
  END IF;

  IF (
    NEW.user_id IS DISTINCT FROM OLD.user_id
    OR NEW.approval_status IS DISTINCT FROM OLD.approval_status
    OR NEW.is_approved IS DISTINCT FROM OLD.is_approved
    OR NEW.reviewed_by IS DISTINCT FROM OLD.reviewed_by
    OR NEW.reviewed_at IS DISTINCT FROM OLD.reviewed_at
    OR NEW.rejection_reason IS DISTINCT FROM OLD.rejection_reason
    OR NEW.cash_on_hand_pesewas IS DISTINCT FROM OLD.cash_on_hand_pesewas
  ) THEN
    IF current_user IN ('postgres', 'supabase_admin', 'service_role')
       OR COALESCE(current_setting('role', true), '') = 'service_role'
       OR private.is_admin() THEN
      RETURN NEW;
    END IF;
    RAISE EXCEPTION 'Only admins may modify protected rider profile fields'
      USING ERRCODE = '42501';
  END IF;

  RETURN NEW;
END;
$$;

CREATE TRIGGER guard_rider_profiles_privileged_columns
  BEFORE UPDATE ON public.rider_profiles
  FOR EACH ROW
  EXECUTE FUNCTION private.guard_rider_profile_columns();

-- 6. Row-Level Security Policies
ALTER TABLE public.vendors ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.vendor_staff ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.rider_profiles ENABLE ROW LEVEL SECURITY;

-- vendors: public active/approved read, staff own read/update, full admin CRUD, no direct client INSERT
CREATE POLICY "vendors_select_public"
  ON public.vendors
  FOR SELECT
  TO anon, authenticated
  USING (is_active = true AND approval_status = 'approved');

CREATE POLICY "vendors_select_staff"
  ON public.vendors
  FOR SELECT
  TO authenticated
  USING (private.is_vendor_staff(id));

CREATE POLICY "vendors_select_admin"
  ON public.vendors
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "vendors_insert_admin"
  ON public.vendors
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "vendors_update_staff"
  ON public.vendors
  FOR UPDATE
  TO authenticated
  USING (private.is_vendor_staff(id))
  WITH CHECK (private.is_vendor_staff(id));

CREATE POLICY "vendors_update_admin"
  ON public.vendors
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "vendors_delete_admin"
  ON public.vendors
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- vendor_staff: store staff can read own vendor's roster; owner manages manager/staff; admin full CRUD
CREATE POLICY "vendor_staff_select_own"
  ON public.vendor_staff
  FOR SELECT
  TO authenticated
  USING (private.is_vendor_staff(vendor_id));

CREATE POLICY "vendor_staff_select_admin"
  ON public.vendor_staff
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "vendor_staff_insert_owner"
  ON public.vendor_staff
  FOR INSERT
  TO authenticated
  WITH CHECK (
    private.is_vendor_owner(vendor_id)
    AND staff_role IN ('manager', 'staff')
  );

CREATE POLICY "vendor_staff_insert_admin"
  ON public.vendor_staff
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "vendor_staff_update_owner"
  ON public.vendor_staff
  FOR UPDATE
  TO authenticated
  USING (
    private.is_vendor_owner(vendor_id)
    AND staff_role IN ('manager', 'staff')
  )
  WITH CHECK (
    private.is_vendor_owner(vendor_id)
    AND staff_role IN ('manager', 'staff')
  );

CREATE POLICY "vendor_staff_update_admin"
  ON public.vendor_staff
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "vendor_staff_delete_owner"
  ON public.vendor_staff
  FOR DELETE
  TO authenticated
  USING (
    private.is_vendor_owner(vendor_id)
    AND staff_role IN ('manager', 'staff')
  );

CREATE POLICY "vendor_staff_delete_admin"
  ON public.vendor_staff
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- rider_profiles: own select/update (guarded), admin full CRUD, no direct client INSERT
CREATE POLICY "rider_profiles_select_own"
  ON public.rider_profiles
  FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

CREATE POLICY "rider_profiles_select_admin"
  ON public.rider_profiles
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "rider_profiles_insert_admin"
  ON public.rider_profiles
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "rider_profiles_update_own"
  ON public.rider_profiles
  FOR UPDATE
  TO authenticated
  USING (user_id = (SELECT auth.uid()))
  WITH CHECK (user_id = (SELECT auth.uid()));

CREATE POLICY "rider_profiles_update_admin"
  ON public.rider_profiles
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "rider_profiles_delete_admin"
  ON public.rider_profiles
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- 7. Self-Service Onboarding & Admin Review RPCs
CREATE OR REPLACE FUNCTION public.apply_as_rider(
  p_vehicle_type text,
  p_plate_number text,
  p_phone text
)
RETURNS public.rider_profiles
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_plate text := NULLIF(trim(COALESCE(p_plate_number, '')), '');
  v_phone text := NULLIF(trim(COALESCE(p_phone, '')), '');
  v_rider public.rider_profiles;
BEGIN
  IF v_uid IS NULL OR NOT EXISTS (
    SELECT 1 FROM public.profiles WHERE id = v_uid AND is_active = true
  ) THEN
    RAISE EXCEPTION 'Active authenticated account required'
      USING ERRCODE = '42501';
  END IF;

  IF p_vehicle_type NOT IN ('motorbike', 'bicycle', 'foot', 'car') THEN
    RAISE EXCEPTION 'Invalid vehicle_type: %', p_vehicle_type
      USING ERRCODE = '22023';
  END IF;

  INSERT INTO public.rider_profiles (
    user_id, vehicle_type, plate_number, approval_status, is_approved, is_online
  )
  VALUES (
    v_uid, p_vehicle_type, v_plate, 'pending', false, false
  )
  ON CONFLICT (user_id) DO UPDATE
    SET
      vehicle_type = EXCLUDED.vehicle_type,
      plate_number = EXCLUDED.plate_number,
      approval_status = 'pending',
      is_approved = false,
      is_online = false,
      reviewed_by = NULL,
      reviewed_at = NULL,
      rejection_reason = NULL
    WHERE public.rider_profiles.approval_status IN ('pending', 'rejected')
  RETURNING * INTO v_rider;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Rider application is already approved'
      USING ERRCODE = '22023';
  END IF;

  IF v_phone IS NOT NULL THEN
    UPDATE public.profiles
    SET phone = v_phone
    WHERE id = v_uid;
  END IF;

  RETURN v_rider;
END;
$$;

CREATE OR REPLACE FUNCTION public.apply_as_vendor(
  p_name text,
  p_slug text,
  p_description text,
  p_category_tags text[],
  p_campus_location_id bigint,
  p_address_notes text,
  p_phone text
)
RETURNS public.vendors
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_name text := NULLIF(trim(COALESCE(p_name, '')), '');
  v_slug text := NULLIF(lower(trim(COALESCE(p_slug, ''))), '');
  v_desc text := NULLIF(trim(COALESCE(p_description, '')), '');
  v_notes text := NULLIF(trim(COALESCE(p_address_notes, '')), '');
  v_phone text := NULLIF(trim(COALESCE(p_phone, '')), '');
  v_vendor public.vendors;
BEGIN
  IF v_uid IS NULL OR NOT EXISTS (
    SELECT 1 FROM public.profiles WHERE id = v_uid AND is_active = true
  ) THEN
    RAISE EXCEPTION 'Active authenticated account required'
      USING ERRCODE = '42501';
  END IF;

  IF v_name IS NULL THEN
    RAISE EXCEPTION 'Vendor name is required'
      USING ERRCODE = '22023';
  END IF;

  IF v_slug IS NULL THEN
    RAISE EXCEPTION 'Vendor slug is required'
      USING ERRCODE = '22023';
  END IF;

  IF p_campus_location_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM public.campus_locations WHERE id = p_campus_location_id AND is_active = true
  ) THEN
    RAISE EXCEPTION 'Invalid or inactive campus_location_id'
      USING ERRCODE = '22023';
  END IF;

  INSERT INTO public.vendors (
    name, slug, description, category_tags, campus_location_id, address_notes,
    approval_status, is_active, is_open
  )
  VALUES (
    v_name, v_slug, v_desc, COALESCE(p_category_tags, '{}'), p_campus_location_id, v_notes,
    'pending', false, false
  )
  RETURNING * INTO v_vendor;

  INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
  VALUES (v_vendor.id, v_uid, 'owner');

  IF v_phone IS NOT NULL THEN
    UPDATE public.profiles
    SET phone = v_phone
    WHERE id = v_uid;
  END IF;

  RETURN v_vendor;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_review_rider_application(
  p_rider_id uuid,
  p_decision text,
  p_reason text DEFAULT NULL
)
RETURNS public.rider_profiles
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_id uuid := (SELECT auth.uid());
  v_reason text := NULLIF(trim(COALESCE(p_reason, '')), '');
  v_rider public.rider_profiles;
BEGIN
  IF NOT private.is_admin() THEN
    RAISE EXCEPTION 'Admin access required'
      USING ERRCODE = '42501';
  END IF;

  IF p_decision NOT IN ('approved', 'rejected') THEN
    RAISE EXCEPTION 'Invalid decision: %', p_decision
      USING ERRCODE = '22023';
  END IF;

  UPDATE public.rider_profiles
  SET
    approval_status = p_decision,
    is_approved = (p_decision = 'approved'),
    is_online = CASE WHEN p_decision = 'approved' THEN is_online ELSE false END,
    reviewed_by = v_admin_id,
    reviewed_at = now(),
    rejection_reason = CASE WHEN p_decision = 'approved' THEN NULL ELSE v_reason END
  WHERE user_id = p_rider_id
  RETURNING * INTO v_rider;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Rider application not found'
      USING ERRCODE = 'P0002';
  END IF;

  IF p_decision = 'approved' THEN
    UPDATE public.profiles
    SET role = 'rider'
    WHERE id = p_rider_id
      AND role <> 'admin';
  END IF;

  RETURN v_rider;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_review_vendor_application(
  p_vendor_id bigint,
  p_decision text,
  p_reason text DEFAULT NULL
)
RETURNS public.vendors
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_admin_id uuid := (SELECT auth.uid());
  v_reason text := NULLIF(trim(COALESCE(p_reason, '')), '');
  v_vendor public.vendors;
BEGIN
  IF NOT private.is_admin() THEN
    RAISE EXCEPTION 'Admin access required'
      USING ERRCODE = '42501';
  END IF;

  IF p_decision NOT IN ('approved', 'rejected') THEN
    RAISE EXCEPTION 'Invalid decision: %', p_decision
      USING ERRCODE = '22023';
  END IF;

  UPDATE public.vendors
  SET
    approval_status = p_decision,
    is_active = (p_decision = 'approved'),
    is_open = CASE WHEN p_decision = 'approved' THEN is_open ELSE false END,
    reviewed_by = v_admin_id,
    reviewed_at = now(),
    rejection_reason = CASE WHEN p_decision = 'approved' THEN NULL ELSE v_reason END
  WHERE id = p_vendor_id
  RETURNING * INTO v_vendor;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Vendor application not found'
      USING ERRCODE = 'P0002';
  END IF;

  IF p_decision = 'approved' THEN
    UPDATE public.profiles
    SET role = 'vendor'
    WHERE id IN (
      SELECT vs.user_id
      FROM public.vendor_staff AS vs
      WHERE vs.vendor_id = p_vendor_id
        AND vs.staff_role = 'owner'
    )
      AND role <> 'admin';
  END IF;

  RETURN v_vendor;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_set_user_role(
  p_user_id uuid,
  p_role text,
  p_vendor_id bigint DEFAULT NULL
)
RETURNS public.profiles
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_profile public.profiles;
BEGIN
  IF NOT private.is_admin() THEN
    RAISE EXCEPTION 'Admin access required'
      USING ERRCODE = '42501';
  END IF;

  IF p_role NOT IN ('customer', 'vendor', 'rider', 'admin') THEN
    RAISE EXCEPTION 'Invalid role: %', p_role
      USING ERRCODE = '22023';
  END IF;

  UPDATE public.profiles
  SET role = p_role
  WHERE id = p_user_id
  RETURNING * INTO v_profile;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'User profile not found'
      USING ERRCODE = 'P0002';
  END IF;

  IF p_role = 'vendor' AND p_vendor_id IS NOT NULL THEN
    IF NOT EXISTS (SELECT 1 FROM public.vendors WHERE id = p_vendor_id) THEN
      RAISE EXCEPTION 'Vendor not found'
        USING ERRCODE = 'P0002';
    END IF;

    INSERT INTO public.vendor_staff (vendor_id, user_id, staff_role)
    VALUES (p_vendor_id, p_user_id, 'staff')
    ON CONFLICT (vendor_id, user_id) DO NOTHING;
  END IF;

  IF p_role <> 'rider' THEN
    UPDATE public.rider_profiles
    SET is_online = false
    WHERE user_id = p_user_id
      AND is_online = true;
  END IF;

  RETURN v_profile;
END;
$$;

REVOKE ALL ON FUNCTION public.apply_as_rider(text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.apply_as_rider(text, text, text) TO authenticated;

REVOKE ALL ON FUNCTION public.apply_as_vendor(text, text, text, text[], bigint, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.apply_as_vendor(text, text, text, text[], bigint, text, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_review_rider_application(uuid, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_review_rider_application(uuid, text, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_review_vendor_application(bigint, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_review_vendor_application(bigint, text, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_set_user_role(uuid, text, bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_set_user_role(uuid, text, bigint) TO authenticated;
