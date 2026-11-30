-- Financial ledgers, storage buckets & proof policies, atomic dispatch,
-- dual confirmation, and admin override/settlement RPCs.

-- =============================================================================
-- 1. Financial Ledger Tables (append-only, mutations via RPC only)
-- =============================================================================
CREATE TABLE public.rider_cash_ledger (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  rider_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  order_id bigint REFERENCES public.orders(id) ON DELETE RESTRICT,
  entry_type text NOT NULL CHECK (entry_type IN ('cod_collected', 'cash_remitted', 'adjustment')),
  amount_pesewas integer NOT NULL CHECK (amount_pesewas <> 0),
  note text,
  recorded_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX rider_cash_ledger_rider_created_idx
  ON public.rider_cash_ledger (rider_id, created_at DESC);
CREATE INDEX rider_cash_ledger_order_id_idx
  ON public.rider_cash_ledger (order_id);
CREATE INDEX rider_cash_ledger_recorded_by_idx
  ON public.rider_cash_ledger (recorded_by);
CREATE UNIQUE INDEX rider_cash_ledger_cod_order_uidx
  ON public.rider_cash_ledger (order_id)
  WHERE order_id IS NOT NULL AND entry_type = 'cod_collected';

CREATE TABLE public.vendor_payout_ledger (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  vendor_id bigint NOT NULL REFERENCES public.vendors(id) ON DELETE RESTRICT,
  order_id bigint REFERENCES public.orders(id) ON DELETE RESTRICT,
  entry_type text NOT NULL CHECK (entry_type IN ('order_earning', 'payout_settled', 'adjustment')),
  amount_pesewas integer NOT NULL,
  note text,
  recorded_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX vendor_payout_ledger_vendor_created_idx
  ON public.vendor_payout_ledger (vendor_id, created_at DESC);
CREATE INDEX vendor_payout_ledger_order_id_idx
  ON public.vendor_payout_ledger (order_id);
CREATE INDEX vendor_payout_ledger_recorded_by_idx
  ON public.vendor_payout_ledger (recorded_by);
CREATE UNIQUE INDEX vendor_payout_ledger_earning_order_uidx
  ON public.vendor_payout_ledger (order_id)
  WHERE order_id IS NOT NULL AND entry_type = 'order_earning';

CREATE TABLE public.rider_payout_ledger (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  rider_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  order_id bigint REFERENCES public.orders(id) ON DELETE RESTRICT,
  entry_type text NOT NULL CHECK (entry_type IN ('delivery_earning', 'payout_settled', 'adjustment')),
  amount_pesewas integer NOT NULL,
  note text,
  recorded_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX rider_payout_ledger_rider_created_idx
  ON public.rider_payout_ledger (rider_id, created_at DESC);
CREATE INDEX rider_payout_ledger_order_id_idx
  ON public.rider_payout_ledger (order_id);
CREATE INDEX rider_payout_ledger_recorded_by_idx
  ON public.rider_payout_ledger (recorded_by);
CREATE UNIQUE INDEX rider_payout_ledger_earning_order_uidx
  ON public.rider_payout_ledger (order_id)
  WHERE order_id IS NOT NULL AND entry_type = 'delivery_earning';

-- Block all direct client writes; enable RLS with SELECT-only policies
REVOKE INSERT, UPDATE, DELETE ON
  public.rider_cash_ledger,
  public.vendor_payout_ledger,
  public.rider_payout_ledger
FROM anon, authenticated;

ALTER TABLE public.rider_cash_ledger ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.vendor_payout_ledger ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.rider_payout_ledger ENABLE ROW LEVEL SECURITY;

CREATE POLICY "rider_cash_ledger_select_own"
  ON public.rider_cash_ledger
  FOR SELECT
  TO authenticated
  USING (rider_id = (SELECT auth.uid()));

CREATE POLICY "rider_cash_ledger_select_admin"
  ON public.rider_cash_ledger
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "vendor_payout_ledger_select_staff"
  ON public.vendor_payout_ledger
  FOR SELECT
  TO authenticated
  USING (private.is_vendor_staff(vendor_id));

CREATE POLICY "vendor_payout_ledger_select_admin"
  ON public.vendor_payout_ledger
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "rider_payout_ledger_select_own"
  ON public.rider_payout_ledger
  FOR SELECT
  TO authenticated
  USING (rider_id = (SELECT auth.uid()));

CREATE POLICY "rider_payout_ledger_select_admin"
  ON public.rider_payout_ledger
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

-- =============================================================================
-- 2. Storage Buckets & Storage Object RLS Policies
-- =============================================================================
INSERT INTO storage.buckets (id, name, public)
VALUES
  ('public-assets', 'public-assets', true),
  ('delivery-proofs', 'delivery-proofs', false)
ON CONFLICT (id) DO NOTHING;

-- public-assets: public read; writes scoped to vendors/<vendor_id>/..., avatars/<uid>/..., or admin
CREATE POLICY "public_assets_select_public"
  ON storage.objects
  FOR SELECT
  TO anon, authenticated
  USING (bucket_id = 'public-assets');

CREATE POLICY "public_assets_insert_authorized"
  ON storage.objects
  FOR INSERT
  TO authenticated
  WITH CHECK (
    bucket_id = 'public-assets'
    AND (
      private.is_admin()
      OR (
        (owner IS NULL OR owner = (SELECT auth.uid()))
        AND (owner_id IS NULL OR owner_id = (SELECT auth.uid())::text)
        AND (
          (name LIKE 'avatars/' || (SELECT auth.uid())::text || '/_%')
          OR (
            CASE
              WHEN name ~ '^vendors/[0-9]+/.+' THEN
                COALESCE(private.is_vendor_staff(split_part(name, '/', 2)::bigint), false)
              ELSE false
            END
          )
        )
      )
    )
  );

CREATE POLICY "public_assets_update_authorized"
  ON storage.objects
  FOR UPDATE
  TO authenticated
  USING (
    bucket_id = 'public-assets'
    AND (
      private.is_admin()
      OR (name LIKE 'avatars/' || (SELECT auth.uid())::text || '/_%')
      OR (
        CASE
          WHEN name ~ '^vendors/[0-9]+/.+' THEN
            COALESCE(private.is_vendor_staff(split_part(name, '/', 2)::bigint), false)
          ELSE false
        END
      )
    )
  )
  WITH CHECK (
    bucket_id = 'public-assets'
    AND (
      private.is_admin()
      OR (
        (owner IS NULL OR owner = (SELECT auth.uid()))
        AND (owner_id IS NULL OR owner_id = (SELECT auth.uid())::text)
        AND (
          (name LIKE 'avatars/' || (SELECT auth.uid())::text || '/_%')
          OR (
            CASE
              WHEN name ~ '^vendors/[0-9]+/.+' THEN
                COALESCE(private.is_vendor_staff(split_part(name, '/', 2)::bigint), false)
              ELSE false
            END
          )
        )
      )
    )
  );

CREATE POLICY "public_assets_delete_authorized"
  ON storage.objects
  FOR DELETE
  TO authenticated
  USING (
    bucket_id = 'public-assets'
    AND (
      private.is_admin()
      OR (name LIKE 'avatars/' || (SELECT auth.uid())::text || '/_%')
      OR (
        CASE
          WHEN name ~ '^vendors/[0-9]+/.+' THEN
            COALESCE(private.is_vendor_staff(split_part(name, '/', 2)::bigint), false)
          ELSE false
        END
      )
    )
  );

-- delivery-proofs: private; assigned rider INSERT/SELECT/UPDATE when picked_up; customer & admin SELECT
CREATE POLICY "delivery_proofs_select_authorized"
  ON storage.objects
  FOR SELECT
  TO authenticated
  USING (
    bucket_id = 'delivery-proofs'
    AND (
      private.is_admin()
      OR (
        CASE
          WHEN name ~ '^[0-9]+/.+' THEN
            EXISTS (
              SELECT 1
              FROM public.orders AS o
              WHERE o.id = split_part(name, '/', 1)::bigint
                AND (
                  o.customer_id = (SELECT auth.uid())
                  OR (o.rider_id = (SELECT auth.uid()) AND o.status = 'picked_up')
                )
            )
          ELSE false
        END
      )
    )
  );

CREATE POLICY "delivery_proofs_insert_assigned_rider"
  ON storage.objects
  FOR INSERT
  TO authenticated
  WITH CHECK (
    bucket_id = 'delivery-proofs'
    AND COALESCE(NULLIF(owner_id, ''), owner::text) = (SELECT auth.uid())::text
    AND (owner IS NULL OR owner = (SELECT auth.uid()))
    AND (owner_id IS NULL OR owner_id = (SELECT auth.uid())::text)
    AND (
      CASE
        WHEN name ~ '^[0-9]+/.+' THEN
          EXISTS (
            SELECT 1
            FROM public.orders AS o
            WHERE o.id = split_part(name, '/', 1)::bigint
              AND o.fulfillment_mode = 'delivery'
              AND o.rider_id = (SELECT auth.uid())
              AND o.status = 'picked_up'
          )
        ELSE false
      END
    )
  );

CREATE POLICY "delivery_proofs_update_assigned_rider"
  ON storage.objects
  FOR UPDATE
  TO authenticated
  USING (
    bucket_id = 'delivery-proofs'
    AND COALESCE(NULLIF(owner_id, ''), owner::text) = (SELECT auth.uid())::text
    AND (owner IS NULL OR owner = (SELECT auth.uid()))
    AND (owner_id IS NULL OR owner_id = (SELECT auth.uid())::text)
    AND (
      CASE
        WHEN name ~ '^[0-9]+/.+' THEN
          EXISTS (
            SELECT 1
            FROM public.orders AS o
            WHERE o.id = split_part(name, '/', 1)::bigint
              AND o.fulfillment_mode = 'delivery'
              AND o.rider_id = (SELECT auth.uid())
              AND o.status = 'picked_up'
          )
        ELSE false
      END
    )
  )
  WITH CHECK (
    bucket_id = 'delivery-proofs'
    AND COALESCE(NULLIF(owner_id, ''), owner::text) = (SELECT auth.uid())::text
    AND (owner IS NULL OR owner = (SELECT auth.uid()))
    AND (owner_id IS NULL OR owner_id = (SELECT auth.uid())::text)
    AND (
      CASE
        WHEN name ~ '^[0-9]+/.+' THEN
          EXISTS (
            SELECT 1
            FROM public.orders AS o
            WHERE o.id = split_part(name, '/', 1)::bigint
              AND o.fulfillment_mode = 'delivery'
              AND o.rider_id = (SELECT auth.uid())
              AND o.status = 'picked_up'
          )
        ELSE false
      END
    )
  );

-- =============================================================================
-- 3. Private Shared Delivery Finalization & Ledger Posting Helper
-- =============================================================================
CREATE OR REPLACE FUNCTION private.finalize_delivery_and_post_ledgers(
  p_order public.orders,
  p_actor_id uuid,
  p_actor_role text,
  p_event_type text,
  p_photo_path text,
  p_note text
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_prev_status text := p_order.status;
  v_updated_order public.orders;
BEGIN
  UPDATE public.orders
  SET
    status = 'delivered',
    delivered_at = now(),
    delivery_photo_path = COALESCE(p_photo_path, delivery_photo_path),
    payment_status = CASE
      WHEN payment_method = 'cod' THEN 'paid'
      ELSE payment_status
    END
  WHERE id = p_order.id
  RETURNING * INTO v_updated_order;

  UPDATE public.order_secrets
  SET verified_at = now()
  WHERE order_id = v_updated_order.id;

  INSERT INTO public.vendor_payout_ledger (
    vendor_id, order_id, entry_type, amount_pesewas, note, recorded_by
  )
  VALUES (
    v_updated_order.vendor_id,
    v_updated_order.id,
    'order_earning',
    v_updated_order.vendor_net_pesewas,
    p_note,
    p_actor_id
  );

  IF v_updated_order.fulfillment_mode = 'delivery' THEN
    INSERT INTO public.rider_payout_ledger (
      rider_id, order_id, entry_type, amount_pesewas, note, recorded_by
    )
    VALUES (
      v_updated_order.rider_id,
      v_updated_order.id,
      'delivery_earning',
      v_updated_order.rider_payout_pesewas,
      p_note,
      p_actor_id
    );

    IF v_updated_order.payment_method = 'cod' THEN
      INSERT INTO public.rider_cash_ledger (
        rider_id, order_id, entry_type, amount_pesewas, note, recorded_by
      )
      VALUES (
        v_updated_order.rider_id,
        v_updated_order.id,
        'cod_collected',
        v_updated_order.total_pesewas,
        p_note,
        p_actor_id
      );

      PERFORM 1
      FROM public.rider_profiles
      WHERE user_id = v_updated_order.rider_id
      FOR UPDATE;

      UPDATE public.rider_profiles
      SET cash_on_hand_pesewas = cash_on_hand_pesewas + v_updated_order.total_pesewas
      WHERE user_id = v_updated_order.rider_id;
    END IF;
  END IF;

  INSERT INTO public.order_events (
    order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
  )
  VALUES (
    v_updated_order.id,
    p_actor_id,
    p_actor_role,
    p_event_type,
    v_prev_status,
    'delivered',
    jsonb_build_object(
      'delivery_photo_path', v_updated_order.delivery_photo_path,
      'note', p_note
    )
  );

  RETURN v_updated_order;
END;
$$;

REVOKE ALL ON FUNCTION private.finalize_delivery_and_post_ledgers(public.orders, uuid, text, text, text, text) FROM PUBLIC, anon, authenticated;

-- =============================================================================
-- 4. Rider Dispatch & Dual Confirmation RPCs
-- =============================================================================
CREATE OR REPLACE FUNCTION public.claim_delivery_job(
  p_order_id bigint
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_rider public.rider_profiles;
  v_settings public.platform_settings;
  v_order public.orders;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL THEN
    RAISE EXCEPTION 'p_order_id is required' USING ERRCODE = '22023';
  END IF;

  IF NOT COALESCE(private.is_approved_rider(), false) THEN
    RAISE EXCEPTION 'Approved rider account required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_rider
  FROM public.rider_profiles
  WHERE user_id = v_uid
  FOR UPDATE;

  IF NOT FOUND
     OR v_rider.is_approved IS NOT TRUE
     OR v_rider.approval_status <> 'approved'
     OR v_rider.is_online IS NOT TRUE THEN
    RAISE EXCEPTION 'Approved online rider required to claim delivery jobs' USING ERRCODE = '42501';
  END IF;

  IF EXISTS (
    SELECT 1
    FROM public.orders AS o
    WHERE o.rider_id = v_uid
      AND o.status IN ('placed', 'accepted', 'preparing', 'ready_for_pickup', 'picked_up')
  ) THEN
    RAISE EXCEPTION 'Rider already holds an active delivery job' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE SKIP LOCKED;

  IF NOT FOUND THEN
    IF EXISTS (SELECT 1 FROM public.orders WHERE id = p_order_id) THEN
      RAISE EXCEPTION 'Order is currently being claimed by another rider' USING ERRCODE = '22023';
    END IF;
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.fulfillment_mode <> 'delivery' THEN
    RAISE EXCEPTION 'Only delivery orders can be claimed by riders' USING ERRCODE = '22023';
  END IF;

  IF v_order.rider_id IS NOT NULL THEN
    RAISE EXCEPTION 'Order has already been claimed' USING ERRCODE = '22023';
  END IF;

  IF v_order.status NOT IN ('preparing', 'ready_for_pickup') THEN
    RAISE EXCEPTION 'Order cannot be claimed in status %', v_order.status USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_settings
  FROM public.platform_settings
  WHERE id = 1;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Platform settings not configured' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.payment_method = 'cod'
     AND v_rider.cash_on_hand_pesewas >= v_settings.rider_cash_limit_pesewas THEN
    RAISE EXCEPTION 'Rider cash-on-hand limit reached (% pesewas); remit cash before claiming COD orders',
      v_settings.rider_cash_limit_pesewas
      USING ERRCODE = '22023';
  END IF;

  UPDATE public.orders
  SET rider_id = v_uid
  WHERE id = p_order_id
  RETURNING * INTO v_order;

  INSERT INTO public.order_events (
    order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
  )
  VALUES (
    v_order.id,
    v_uid,
    'rider',
    'rider_claimed',
    v_order.status,
    v_order.status,
    jsonb_build_object('rider_id', v_uid)
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.rider_unclaim_delivery(
  p_order_id bigint,
  p_reason text DEFAULT NULL
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_order public.orders;
  v_reason text := NULLIF(trim(COALESCE(p_reason, '')), '');
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL THEN
    RAISE EXCEPTION 'p_order_id is required' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.rider_id IS NULL OR v_order.rider_id <> v_uid THEN
    RAISE EXCEPTION 'Only the assigned rider can unclaim this delivery' USING ERRCODE = '42501';
  END IF;

  IF v_order.status NOT IN ('preparing', 'ready_for_pickup') THEN
    RAISE EXCEPTION 'Cannot unclaim order in status %', v_order.status USING ERRCODE = '22023';
  END IF;

  UPDATE public.orders
  SET rider_id = NULL
  WHERE id = p_order_id
  RETURNING * INTO v_order;

  INSERT INTO public.order_events (
    order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
  )
  VALUES (
    v_order.id,
    v_uid,
    'rider',
    'rider_unclaimed',
    v_order.status,
    v_order.status,
    jsonb_build_object('reason', v_reason)
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.rider_mark_picked_up(
  p_order_id bigint
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_order public.orders;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL THEN
    RAISE EXCEPTION 'p_order_id is required' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.rider_id IS NULL OR v_order.rider_id <> v_uid THEN
    RAISE EXCEPTION 'Only the assigned rider can mark this order as picked up' USING ERRCODE = '42501';
  END IF;

  IF v_order.fulfillment_mode <> 'delivery' OR v_order.status <> 'ready_for_pickup' THEN
    RAISE EXCEPTION 'Order can only be marked picked_up from ready_for_pickup (current: %)', v_order.status
      USING ERRCODE = '22023';
  END IF;

  UPDATE public.orders
  SET
    status = 'picked_up',
    picked_up_at = now()
  WHERE id = p_order_id
  RETURNING * INTO v_order;

  INSERT INTO public.order_events (
    order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
  )
  VALUES (
    v_order.id,
    v_uid,
    'rider',
    'order_picked_up',
    'ready_for_pickup',
    'picked_up',
    '{}'::jsonb
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.confirm_delivery(
  p_order_id bigint,
  p_customer_code text,
  p_photo_path text DEFAULT NULL
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean_code text := NULLIF(trim(COALESCE(p_customer_code, '')), '');
  v_clean_photo text := NULLIF(trim(COALESCE(p_photo_path, '')), '');
  v_order public.orders;
  v_secret public.order_secrets;
  v_obj record;
  v_new_attempts smallint;
  v_actor_role text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL THEN
    RAISE EXCEPTION 'p_order_id is required' USING ERRCODE = '22023';
  END IF;

  IF v_clean_code IS NULL THEN
    RAISE EXCEPTION 'p_customer_code is required' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.fulfillment_mode = 'delivery' THEN
    IF v_order.rider_id IS NULL OR v_order.rider_id <> v_uid THEN
      RAISE EXCEPTION 'Only the assigned rider can confirm delivery' USING ERRCODE = '42501';
    END IF;

    IF v_order.status <> 'picked_up' THEN
      RAISE EXCEPTION 'Delivery can only be confirmed when order is picked_up (current: %)', v_order.status
        USING ERRCODE = '22023';
    END IF;

    IF v_clean_photo IS NULL OR v_clean_photo NOT LIKE (v_order.id::text || '/_%') THEN
      RAISE EXCEPTION 'Delivery confirmation requires a proof photo under <order_id>/' USING ERRCODE = '22023';
    END IF;

    SELECT id, owner, owner_id INTO v_obj
    FROM storage.objects
    WHERE bucket_id = 'delivery-proofs'
      AND name = v_clean_photo
    LIMIT 1;

    IF NOT FOUND THEN
      RAISE EXCEPTION 'Delivery proof photo not found in delivery-proofs bucket' USING ERRCODE = '22023';
    END IF;

    IF COALESCE(NULLIF(v_obj.owner_id, ''), v_obj.owner::text) IS DISTINCT FROM v_uid::text
       OR (v_obj.owner IS NOT NULL AND v_obj.owner IS DISTINCT FROM v_uid) THEN
      RAISE EXCEPTION 'Delivery proof photo must be owned by the assigned rider' USING ERRCODE = '42501';
    END IF;

    v_actor_role := 'rider';
  ELSE
    IF NOT COALESCE(private.is_vendor_staff(v_order.vendor_id), false) THEN
      RAISE EXCEPTION 'Only vendor staff can confirm pickup orders' USING ERRCODE = '42501';
    END IF;

    IF v_order.status <> 'ready_for_pickup' THEN
      RAISE EXCEPTION 'Pickup can only be confirmed when order is ready_for_pickup (current: %)', v_order.status
        USING ERRCODE = '22023';
    END IF;

    IF v_clean_photo IS NOT NULL THEN
      RAISE EXCEPTION 'p_photo_path must be NULL for pickup confirmation' USING ERRCODE = '22023';
    END IF;

    v_actor_role := 'vendor';
  END IF;

  SELECT * INTO v_secret
  FROM public.order_secrets
  WHERE order_id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order secret record not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_secret.locked_at IS NOT NULL THEN
    RAISE EXCEPTION 'Delivery confirmation is locked after too many wrong PIN attempts; admin confirmation required'
      USING ERRCODE = '42501';
  END IF;

  IF v_secret.verified_at IS NOT NULL THEN
    RAISE EXCEPTION 'Order delivery has already been verified' USING ERRCODE = '22023';
  END IF;

  -- Persist failed_attempts / locked_at without rolling back on PL/pgSQL exception:
  -- return the unchanged order (status <> 'delivered') until locked_at is set;
  -- once locked_at IS NOT NULL, subsequent calls raise ERRCODE 42501 above.
  IF v_clean_code IS DISTINCT FROM v_secret.delivery_code THEN
    v_new_attempts := v_secret.failed_attempts + 1;

    UPDATE public.order_secrets
    SET
      failed_attempts = v_new_attempts,
      locked_at = CASE WHEN v_new_attempts >= 5 THEN now() ELSE locked_at END
    WHERE order_id = p_order_id;

    INSERT INTO public.order_events (
      order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
    )
    VALUES (
      v_order.id,
      v_uid,
      v_actor_role,
      'delivery_pin_failed',
      v_order.status,
      v_order.status,
      jsonb_build_object(
        'failed_attempts', v_new_attempts,
        'locked', (v_new_attempts >= 5)
      )
    );

    RETURN v_order;
  END IF;

  RETURN private.finalize_delivery_and_post_ledgers(
    v_order,
    v_uid,
    v_actor_role,
    'delivery_confirmed',
    v_clean_photo,
    NULL
  );
END;
$$;

-- =============================================================================
-- 5. Admin Dispatch, Override, Refund & Settlement RPCs
-- =============================================================================
CREATE OR REPLACE FUNCTION public.admin_assign_rider(
  p_order_id bigint,
  p_rider_id uuid DEFAULT NULL,
  p_force boolean DEFAULT false
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_force boolean := COALESCE(p_force, false);
  v_order public.orders;
  v_prev_rider uuid;
  v_rider record;
  v_settings public.platform_settings;
BEGIN
  IF NOT COALESCE(private.is_admin(), false) THEN
    RAISE EXCEPTION 'Admin access required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL THEN
    RAISE EXCEPTION 'p_order_id is required' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.fulfillment_mode <> 'delivery' THEN
    RAISE EXCEPTION 'Cannot assign a rider to a pickup order' USING ERRCODE = '22023';
  END IF;

  IF v_order.status NOT IN ('placed', 'accepted', 'preparing', 'ready_for_pickup', 'picked_up') THEN
    RAISE EXCEPTION 'Cannot assign or unassign rider in status %', v_order.status USING ERRCODE = '22023';
  END IF;

  v_prev_rider := v_order.rider_id;

  IF p_rider_id IS NOT NULL THEN
    SELECT
      rp.user_id,
      rp.is_approved,
      rp.approval_status,
      rp.cash_on_hand_pesewas,
      p.role,
      p.is_active
    INTO v_rider
    FROM public.rider_profiles AS rp
    JOIN public.profiles AS p ON p.id = rp.user_id
    WHERE rp.user_id = p_rider_id
    FOR UPDATE OF rp;

    IF NOT FOUND THEN
      RAISE EXCEPTION 'Rider profile not found' USING ERRCODE = 'P0002';
    END IF;

    IF v_rider.role <> 'rider'
       OR v_rider.is_active IS NOT TRUE
       OR v_rider.is_approved IS NOT TRUE
       OR v_rider.approval_status <> 'approved' THEN
      RAISE EXCEPTION 'Target user is not an active approved rider' USING ERRCODE = '22023';
    END IF;

    IF NOT v_force THEN
      IF EXISTS (
        SELECT 1
        FROM public.orders AS o
        WHERE o.rider_id = p_rider_id
          AND o.id <> p_order_id
          AND o.status IN ('placed', 'accepted', 'preparing', 'ready_for_pickup', 'picked_up')
      ) THEN
        RAISE EXCEPTION 'Rider already holds an active delivery job (pass p_force = true to override)'
          USING ERRCODE = '22023';
      END IF;

      SELECT * INTO v_settings
      FROM public.platform_settings
      WHERE id = 1;

      IF NOT FOUND THEN
        RAISE EXCEPTION 'Platform settings not configured' USING ERRCODE = 'P0002';
      END IF;

      IF v_order.payment_method = 'cod'
         AND v_rider.cash_on_hand_pesewas >= v_settings.rider_cash_limit_pesewas THEN
        RAISE EXCEPTION 'Rider cash-on-hand limit reached (pass p_force = true to override)'
          USING ERRCODE = '22023';
      END IF;
    END IF;
  END IF;

  UPDATE public.orders
  SET rider_id = p_rider_id
  WHERE id = p_order_id
  RETURNING * INTO v_order;

  INSERT INTO public.order_events (
    order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
  )
  VALUES (
    v_order.id,
    v_uid,
    'admin',
    CASE WHEN p_rider_id IS NULL THEN 'admin_unassigned_rider' ELSE 'admin_assigned_rider' END,
    v_order.status,
    v_order.status,
    jsonb_build_object(
      'previous_rider_id', v_prev_rider,
      'new_rider_id', p_rider_id,
      'force', v_force
    )
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_cancel_order(
  p_order_id bigint,
  p_reason text
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_reason text := NULLIF(trim(COALESCE(p_reason, '')), '');
  v_order public.orders;
  v_prev_status text;
  v_prev_rider uuid;
BEGIN
  IF NOT COALESCE(private.is_admin(), false) THEN
    RAISE EXCEPTION 'Admin access required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL OR v_reason IS NULL THEN
    RAISE EXCEPTION 'p_order_id and non-empty p_reason are required' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.status IN ('delivered', 'cancelled') THEN
    RAISE EXCEPTION 'Cannot cancel order in status %', v_order.status USING ERRCODE = '22023';
  END IF;

  v_prev_status := v_order.status;
  v_prev_rider := v_order.rider_id;

  UPDATE public.orders
  SET
    status = 'cancelled',
    rider_id = NULL,
    cancelled_at = now(),
    cancelled_by = v_uid,
    cancel_reason = v_reason,
    payment_status = CASE
      WHEN payment_method = 'momo' AND payment_status = 'paid' THEN 'refund_pending'
      ELSE payment_status
    END
  WHERE id = p_order_id
  RETURNING * INTO v_order;

  INSERT INTO public.order_events (
    order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
  )
  VALUES (
    v_order.id,
    v_uid,
    'admin',
    'admin_cancelled',
    v_prev_status,
    'cancelled',
    jsonb_build_object(
      'reason', v_reason,
      'unassigned_rider_id', v_prev_rider
    )
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_confirm_delivery(
  p_order_id bigint,
  p_reason text
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_reason text := NULLIF(trim(COALESCE(p_reason, '')), '');
  v_order public.orders;
BEGIN
  IF NOT COALESCE(private.is_admin(), false) THEN
    RAISE EXCEPTION 'Admin access required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL OR v_reason IS NULL THEN
    RAISE EXCEPTION 'p_order_id and non-empty p_reason are required' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.status IN ('delivered', 'cancelled', 'pending_payment', 'payment_failed') THEN
    RAISE EXCEPTION 'Cannot admin-confirm delivery in status %', v_order.status USING ERRCODE = '22023';
  END IF;

  IF v_order.fulfillment_mode = 'delivery' AND v_order.rider_id IS NULL THEN
    RAISE EXCEPTION 'Delivery order must have an assigned rider before admin confirmation' USING ERRCODE = '22023';
  END IF;

  PERFORM 1
  FROM public.order_secrets
  WHERE order_id = p_order_id
  FOR UPDATE;

  RETURN private.finalize_delivery_and_post_ledgers(
    v_order,
    v_uid,
    'admin',
    'admin_confirmed_delivery',
    NULL,
    v_reason
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_mark_order_refunded(
  p_order_id bigint,
  p_refund_reference text
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_ref text := NULLIF(trim(COALESCE(p_refund_reference, '')), '');
  v_order public.orders;
BEGIN
  IF NOT COALESCE(private.is_admin(), false) THEN
    RAISE EXCEPTION 'Admin access required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL OR v_ref IS NULL THEN
    RAISE EXCEPTION 'p_order_id and non-empty p_refund_reference are required' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.payment_status <> 'refund_pending' THEN
    RAISE EXCEPTION 'Order payment_status must be refund_pending (current: %)', v_order.payment_status
      USING ERRCODE = '22023';
  END IF;

  UPDATE public.orders
  SET payment_status = 'refunded'
  WHERE id = p_order_id
  RETURNING * INTO v_order;

  INSERT INTO public.order_events (
    order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
  )
  VALUES (
    v_order.id,
    v_uid,
    'admin',
    'order_refunded',
    v_order.status,
    v_order.status,
    jsonb_build_object('refund_reference', v_ref)
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_record_cash_remittance(
  p_rider_id uuid,
  p_amount_pesewas integer,
  p_note text DEFAULT NULL
)
RETURNS public.rider_cash_ledger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_note text := NULLIF(trim(COALESCE(p_note, '')), '');
  v_rider public.rider_profiles;
  v_entry public.rider_cash_ledger;
BEGIN
  IF NOT COALESCE(private.is_admin(), false) THEN
    RAISE EXCEPTION 'Admin access required' USING ERRCODE = '42501';
  END IF;

  IF p_rider_id IS NULL OR p_amount_pesewas IS NULL OR p_amount_pesewas <= 0 THEN
    RAISE EXCEPTION 'p_rider_id and positive p_amount_pesewas are required' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_rider
  FROM public.rider_profiles
  WHERE user_id = p_rider_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Rider profile not found' USING ERRCODE = 'P0002';
  END IF;

  IF p_amount_pesewas > v_rider.cash_on_hand_pesewas THEN
    RAISE EXCEPTION 'Remittance amount (% pesewas) exceeds rider cash_on_hand_pesewas (% pesewas)',
      p_amount_pesewas, v_rider.cash_on_hand_pesewas
      USING ERRCODE = '22023';
  END IF;

  UPDATE public.rider_profiles
  SET cash_on_hand_pesewas = cash_on_hand_pesewas - p_amount_pesewas
  WHERE user_id = p_rider_id;

  INSERT INTO public.rider_cash_ledger (
    rider_id, order_id, entry_type, amount_pesewas, note, recorded_by
  )
  VALUES (
    p_rider_id,
    NULL,
    'cash_remitted',
    -p_amount_pesewas,
    v_note,
    v_uid
  )
  RETURNING * INTO v_entry;

  RETURN v_entry;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_record_vendor_payout(
  p_vendor_id bigint,
  p_amount_pesewas integer,
  p_note text DEFAULT NULL
)
RETURNS public.vendor_payout_ledger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_note text := NULLIF(trim(COALESCE(p_note, '')), '');
  v_entry public.vendor_payout_ledger;
BEGIN
  IF NOT COALESCE(private.is_admin(), false) THEN
    RAISE EXCEPTION 'Admin access required' USING ERRCODE = '42501';
  END IF;

  IF p_vendor_id IS NULL OR p_amount_pesewas IS NULL OR p_amount_pesewas <= 0 THEN
    RAISE EXCEPTION 'p_vendor_id and positive p_amount_pesewas are required' USING ERRCODE = '22023';
  END IF;

  PERFORM 1
  FROM public.vendors
  WHERE id = p_vendor_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Vendor not found' USING ERRCODE = 'P0002';
  END IF;

  INSERT INTO public.vendor_payout_ledger (
    vendor_id, order_id, entry_type, amount_pesewas, note, recorded_by
  )
  VALUES (
    p_vendor_id,
    NULL,
    'payout_settled',
    -p_amount_pesewas,
    v_note,
    v_uid
  )
  RETURNING * INTO v_entry;

  RETURN v_entry;
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_record_rider_payout(
  p_rider_id uuid,
  p_amount_pesewas integer,
  p_note text DEFAULT NULL
)
RETURNS public.rider_payout_ledger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_note text := NULLIF(trim(COALESCE(p_note, '')), '');
  v_entry public.rider_payout_ledger;
BEGIN
  IF NOT COALESCE(private.is_admin(), false) THEN
    RAISE EXCEPTION 'Admin access required' USING ERRCODE = '42501';
  END IF;

  IF p_rider_id IS NULL OR p_amount_pesewas IS NULL OR p_amount_pesewas <= 0 THEN
    RAISE EXCEPTION 'p_rider_id and positive p_amount_pesewas are required' USING ERRCODE = '22023';
  END IF;

  PERFORM 1
  FROM public.rider_profiles
  WHERE user_id = p_rider_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Rider profile not found' USING ERRCODE = 'P0002';
  END IF;

  INSERT INTO public.rider_payout_ledger (
    rider_id, order_id, entry_type, amount_pesewas, note, recorded_by
  )
  VALUES (
    p_rider_id,
    NULL,
    'payout_settled',
    -p_amount_pesewas,
    v_note,
    v_uid
  )
  RETURNING * INTO v_entry;

  RETURN v_entry;
END;
$$;

-- =============================================================================
-- 6. Function Execute Grants & Revokes
-- =============================================================================
REVOKE ALL ON FUNCTION public.claim_delivery_job(bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.claim_delivery_job(bigint) TO authenticated;

REVOKE ALL ON FUNCTION public.rider_unclaim_delivery(bigint, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.rider_unclaim_delivery(bigint, text) TO authenticated;

REVOKE ALL ON FUNCTION public.rider_mark_picked_up(bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.rider_mark_picked_up(bigint) TO authenticated;

REVOKE ALL ON FUNCTION public.confirm_delivery(bigint, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.confirm_delivery(bigint, text, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_assign_rider(bigint, uuid, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_assign_rider(bigint, uuid, boolean) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_cancel_order(bigint, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_cancel_order(bigint, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_confirm_delivery(bigint, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_confirm_delivery(bigint, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_mark_order_refunded(bigint, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_mark_order_refunded(bigint, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_record_cash_remittance(uuid, integer, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_record_cash_remittance(uuid, integer, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_record_vendor_payout(bigint, integer, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_record_vendor_payout(bigint, integer, text) TO authenticated;

REVOKE ALL ON FUNCTION public.admin_record_rider_payout(uuid, integer, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_record_rider_payout(uuid, integer, text) TO authenticated;
