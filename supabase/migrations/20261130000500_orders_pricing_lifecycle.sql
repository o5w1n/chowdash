-- Orders, order_secrets, order_items, order_item_options, order_events, payments, reviews,
-- server-authoritative pricing engine, lifecycle RPCs, service-role payment RPCs, and RLS policies.

-- 1. Sequence & Orders Table
CREATE SEQUENCE public.order_code_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE public.orders (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_code text NOT NULL UNIQUE DEFAULT ('CD-' || lpad(nextval('public.order_code_seq')::text, 6, '0')),
  customer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  vendor_id bigint NOT NULL REFERENCES public.vendors(id) ON DELETE RESTRICT,
  rider_id uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  fulfillment_mode text NOT NULL CHECK (fulfillment_mode IN ('delivery', 'pickup')),
  payment_method text NOT NULL CHECK (payment_method IN ('momo', 'cod')),
  payment_status text NOT NULL CHECK (payment_status IN ('pending', 'paid', 'failed', 'refund_pending', 'refunded')),
  status text NOT NULL CHECK (
    status IN (
      'pending_payment',
      'payment_failed',
      'placed',
      'accepted',
      'preparing',
      'ready_for_pickup',
      'picked_up',
      'delivered',
      'cancelled'
    )
  ),
  campus_location_id bigint REFERENCES public.campus_locations(id) ON DELETE SET NULL,
  delivery_zone_id bigint REFERENCES public.delivery_zones(id) ON DELETE SET NULL,
  delivery_location_name text,
  delivery_notes text,
  delivery_lat double precision,
  delivery_lng double precision,
  subtotal_pesewas integer NOT NULL CHECK (subtotal_pesewas >= 0),
  delivery_fee_pesewas integer NOT NULL CHECK (delivery_fee_pesewas >= 0),
  service_fee_pesewas integer NOT NULL CHECK (service_fee_pesewas >= 0),
  total_pesewas integer NOT NULL CHECK (total_pesewas >= 0),
  commission_bps integer NOT NULL CHECK (commission_bps >= 0 AND commission_bps <= 10000),
  commission_pesewas integer NOT NULL CHECK (commission_pesewas >= 0),
  vendor_net_pesewas integer NOT NULL CHECK (vendor_net_pesewas >= 0),
  rider_payout_pesewas integer NOT NULL CHECK (rider_payout_pesewas >= 0),
  delivery_photo_path text,
  cancel_reason text,
  cancelled_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  placed_at timestamptz,
  accepted_at timestamptz,
  preparing_at timestamptz,
  ready_at timestamptz,
  picked_up_at timestamptz,
  delivered_at timestamptz,
  cancelled_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX orders_customer_created_idx ON public.orders (customer_id, created_at DESC);
CREATE INDEX orders_vendor_status_created_idx ON public.orders (vendor_id, status, created_at DESC);
CREATE INDEX orders_rider_status_idx ON public.orders (rider_id, status);
CREATE INDEX orders_open_dispatch_idx
  ON public.orders (ready_at, created_at)
  WHERE fulfillment_mode = 'delivery'
    AND rider_id IS NULL
    AND status IN ('preparing', 'ready_for_pickup');
CREATE INDEX orders_campus_location_id_idx ON public.orders (campus_location_id);
CREATE INDEX orders_delivery_zone_id_idx ON public.orders (delivery_zone_id);
CREATE INDEX orders_cancelled_by_idx ON public.orders (cancelled_by);

CREATE TRIGGER set_orders_updated_at
  BEFORE UPDATE ON public.orders
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

-- 2. Order Secrets (strictly separated from orders so delivery_code is never exposed to vendors/riders)
CREATE TABLE public.order_secrets (
  order_id bigint PRIMARY KEY REFERENCES public.orders(id) ON DELETE CASCADE,
  delivery_code text NOT NULL CHECK (delivery_code ~ '^[0-9]{4}$'),
  failed_attempts smallint NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
  locked_at timestamptz,
  verified_at timestamptz
);

-- 3. Order Items & Order Item Options
CREATE TABLE public.order_items (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_id bigint NOT NULL REFERENCES public.orders(id) ON DELETE CASCADE,
  menu_item_id bigint NOT NULL REFERENCES public.menu_items(id) ON DELETE RESTRICT,
  item_name text NOT NULL,
  unit_price_pesewas integer NOT NULL CHECK (unit_price_pesewas >= 0),
  quantity integer NOT NULL CHECK (quantity > 0),
  line_total_pesewas integer NOT NULL CHECK (line_total_pesewas >= 0),
  special_instructions text
);

CREATE INDEX order_items_order_id_idx ON public.order_items (order_id);
CREATE INDEX order_items_menu_item_id_idx ON public.order_items (menu_item_id);

CREATE TABLE public.order_item_options (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_item_id bigint NOT NULL REFERENCES public.order_items(id) ON DELETE CASCADE,
  option_group_name text NOT NULL,
  option_name text NOT NULL,
  price_delta_pesewas integer NOT NULL CHECK (price_delta_pesewas >= 0)
);

CREATE INDEX order_item_options_order_item_id_idx ON public.order_item_options (order_item_id);

-- 4. Order Events (append-only audit trail)
CREATE TABLE public.order_events (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_id bigint NOT NULL REFERENCES public.orders(id) ON DELETE CASCADE,
  actor_id uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  actor_role text NOT NULL,
  event_type text NOT NULL,
  from_status text,
  to_status text,
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX order_events_order_created_idx ON public.order_events (order_id, created_at ASC);
CREATE INDEX order_events_actor_id_idx ON public.order_events (actor_id);

-- 5. Payments
CREATE TABLE public.payments (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_id bigint NOT NULL REFERENCES public.orders(id) ON DELETE CASCADE,
  customer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  provider text NOT NULL DEFAULT 'paystack',
  channel text NOT NULL DEFAULT 'mobile_money',
  reference text NOT NULL UNIQUE,
  amount_pesewas integer NOT NULL CHECK (amount_pesewas > 0),
  currency text NOT NULL DEFAULT 'GHS' CHECK (currency = 'GHS'),
  status text NOT NULL CHECK (status IN ('initialized', 'success', 'failed', 'abandoned')),
  authorization_url text,
  access_code text,
  provider_payload jsonb,
  paid_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX payments_order_id_idx ON public.payments (order_id);
CREATE INDEX payments_customer_id_idx ON public.payments (customer_id);

CREATE TRIGGER set_payments_updated_at
  BEFORE UPDATE ON public.payments
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

-- 6. Reviews & Vendor Rating Recalculation Trigger
CREATE TABLE public.reviews (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_id bigint NOT NULL UNIQUE REFERENCES public.orders(id) ON DELETE CASCADE,
  customer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  vendor_id bigint NOT NULL REFERENCES public.vendors(id) ON DELETE CASCADE,
  rating smallint NOT NULL CHECK (rating BETWEEN 1 AND 5),
  comment text,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX reviews_vendor_created_idx ON public.reviews (vendor_id, created_at DESC);
CREATE INDEX reviews_customer_id_idx ON public.reviews (customer_id);

-- SECURITY DEFINER so customer review inserts can refresh guarded vendors.rating_avg/rating_count.
CREATE OR REPLACE FUNCTION private.recalculate_vendor_rating()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_target_vendor_id bigint;
BEGIN
  IF TG_OP = 'DELETE' THEN
    v_target_vendor_id := OLD.vendor_id;
  ELSE
    v_target_vendor_id := NEW.vendor_id;
  END IF;

  UPDATE public.vendors AS v
  SET
    rating_count = stats.cnt,
    rating_avg = stats.avg_rating
  FROM (
    SELECT
      count(*)::integer AS cnt,
      COALESCE(round(avg(r.rating)::numeric, 2), 0.00)::numeric(3,2) AS avg_rating
    FROM public.reviews AS r
    WHERE r.vendor_id = v_target_vendor_id
  ) AS stats
  WHERE v.id = v_target_vendor_id;

  IF TG_OP = 'UPDATE' AND OLD.vendor_id IS DISTINCT FROM NEW.vendor_id THEN
    UPDATE public.vendors AS v
    SET
      rating_count = stats.cnt,
      rating_avg = stats.avg_rating
    FROM (
      SELECT
        count(*)::integer AS cnt,
        COALESCE(round(avg(r.rating)::numeric, 2), 0.00)::numeric(3,2) AS avg_rating
      FROM public.reviews AS r
      WHERE r.vendor_id = OLD.vendor_id
    ) AS stats
    WHERE v.id = OLD.vendor_id;
  END IF;

  RETURN COALESCE(NEW, OLD);
END;
$$;

REVOKE ALL ON FUNCTION private.recalculate_vendor_rating() FROM PUBLIC, anon, authenticated;

CREATE TRIGGER recalculate_vendor_rating_after_review
  AFTER INSERT OR UPDATE OR DELETE ON public.reviews
  FOR EACH ROW
  EXECUTE FUNCTION private.recalculate_vendor_rating();

-- 7. Block Direct Client Writes & Enable RLS
REVOKE INSERT, UPDATE, DELETE ON
  public.orders,
  public.order_secrets,
  public.order_items,
  public.order_item_options,
  public.order_events,
  public.payments
FROM anon, authenticated;

ALTER TABLE public.orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.order_secrets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.order_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.order_item_options ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.order_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.reviews ENABLE ROW LEVEL SECURITY;

-- orders: SELECT-only policies (mutations via RPC)
CREATE POLICY "orders_select_customer"
  ON public.orders
  FOR SELECT
  TO authenticated
  USING (customer_id = (SELECT auth.uid()));

CREATE POLICY "orders_select_vendor_staff"
  ON public.orders
  FOR SELECT
  TO authenticated
  USING (
    private.is_vendor_staff(vendor_id)
    AND EXISTS (
      SELECT 1
      FROM public.vendors AS v
      WHERE v.id = orders.vendor_id
        AND v.approval_status = 'approved'
    )
  );

CREATE POLICY "orders_select_rider"
  ON public.orders
  FOR SELECT
  TO authenticated
  USING (
    rider_id = (SELECT auth.uid())
    OR (
      fulfillment_mode = 'delivery'
      AND rider_id IS NULL
      AND status IN ('preparing', 'ready_for_pickup')
      AND private.is_approved_rider()
      AND EXISTS (
        SELECT 1
        FROM public.rider_profiles AS rp
        WHERE rp.user_id = (SELECT auth.uid())
          AND rp.is_online = true
      )
    )
  );

CREATE POLICY "orders_select_admin"
  ON public.orders
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

-- order_secrets: customer own order and admin only (never vendors or riders)
CREATE POLICY "order_secrets_select_customer"
  ON public.order_secrets
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.orders AS o
      WHERE o.id = order_secrets.order_id
        AND o.customer_id = (SELECT auth.uid())
    )
  );

CREATE POLICY "order_secrets_select_admin"
  ON public.order_secrets
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

-- order_items: inherits order visibility via orders RLS
CREATE POLICY "order_items_select_visible_order"
  ON public.order_items
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.orders AS o
      WHERE o.id = order_items.order_id
    )
  );

-- order_item_options: inherits order visibility via order_items -> orders RLS
CREATE POLICY "order_item_options_select_visible_order"
  ON public.order_item_options
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.order_items AS oi
      JOIN public.orders AS o ON o.id = oi.order_id
      WHERE oi.id = order_item_options.order_item_id
    )
  );

-- order_events: inherits order visibility via orders RLS
CREATE POLICY "order_events_select_visible_order"
  ON public.order_events
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.orders AS o
      WHERE o.id = order_events.order_id
    )
  );

-- payments: customer own and admin only
CREATE POLICY "payments_select_customer"
  ON public.payments
  FOR SELECT
  TO authenticated
  USING (customer_id = (SELECT auth.uid()));

CREATE POLICY "payments_select_admin"
  ON public.payments
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

-- reviews: public SELECT, customer INSERT on own delivered order, admin full CRUD
CREATE POLICY "reviews_select_public"
  ON public.reviews
  FOR SELECT
  TO anon, authenticated
  USING (true);

CREATE POLICY "reviews_insert_customer_delivered"
  ON public.reviews
  FOR INSERT
  TO authenticated
  WITH CHECK (
    customer_id = (SELECT auth.uid())
    AND EXISTS (
      SELECT 1
      FROM public.orders AS o
      WHERE o.id = reviews.order_id
        AND o.customer_id = (SELECT auth.uid())
        AND o.vendor_id = reviews.vendor_id
        AND o.status = 'delivered'
    )
  );

CREATE POLICY "reviews_insert_admin"
  ON public.reviews
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "reviews_update_admin"
  ON public.reviews
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "reviews_delete_admin"
  ON public.reviews
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- 8. Pricing, Checkout, Tracking, Contact, Lifecycle & Payment RPCs

CREATE OR REPLACE FUNCTION public.create_order(
  p_vendor_id bigint,
  p_fulfillment_mode text,
  p_payment_method text,
  p_campus_location_id bigint,
  p_delivery_notes text,
  p_contact_phone text,
  p_items jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_profile public.profiles;
  v_clean_phone text := NULLIF(trim(COALESCE(p_contact_phone, '')), '');
  v_effective_phone text;
  v_settings public.platform_settings;
  v_vendor public.vendors;
  v_location record;
  v_campus_location_id bigint := NULL;
  v_delivery_zone_id bigint := NULL;
  v_delivery_location_name text := NULL;
  v_delivery_lat double precision := NULL;
  v_delivery_lng double precision := NULL;
  v_delivery_fee integer := 0;
  v_service_fee integer := 0;
  v_subtotal integer := 0;
  v_total integer := 0;
  v_commission_bps integer;
  v_commission_pesewas integer;
  v_vendor_net_pesewas integer;
  v_rider_payout_pesewas integer;
  v_initial_status text;
  v_placed_at timestamptz := NULL;
  v_item_json jsonb;
  v_menu_item_id bigint;
  v_quantity integer;
  v_menu_item public.menu_items;
  v_option_ids_json jsonb;
  v_option_ids bigint[];
  v_unique_opt_count integer;
  v_valid_opt_count integer;
  v_options_delta integer;
  v_options_snapshot jsonb;
  v_unit_price integer;
  v_line_total integer;
  v_item_snapshots jsonb := '[]'::jsonb;
  v_item_snap jsonb;
  v_group record;
  v_required_min integer;
  v_order public.orders;
  v_order_item_id bigint;
  v_rand_bytes bytea;
  v_delivery_code text;
  v_clean_notes text := NULLIF(trim(COALESCE(p_delivery_notes, '')), '');
  v_special_instructions text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_profile
  FROM public.profiles
  WHERE id = v_uid
    AND is_active = true;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Active user profile required' USING ERRCODE = '42501';
  END IF;

  v_effective_phone := COALESCE(v_clean_phone, NULLIF(trim(COALESCE(v_profile.phone, '')), ''));
  IF v_effective_phone IS NULL THEN
    RAISE EXCEPTION 'A contact phone number is required to place an order' USING ERRCODE = '22023';
  END IF;

  IF v_clean_phone IS NOT NULL AND v_clean_phone IS DISTINCT FROM v_profile.phone THEN
    UPDATE public.profiles
    SET phone = v_clean_phone
    WHERE id = v_uid;
  END IF;

  IF p_fulfillment_mode NOT IN ('delivery', 'pickup') THEN
    RAISE EXCEPTION 'Invalid fulfillment_mode: %', p_fulfillment_mode USING ERRCODE = '22023';
  END IF;

  IF p_payment_method NOT IN ('momo', 'cod') THEN
    RAISE EXCEPTION 'Invalid payment_method: %', p_payment_method USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_settings
  FROM public.platform_settings
  WHERE id = 1;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Platform settings not configured' USING ERRCODE = 'P0002';
  END IF;

  SELECT * INTO v_vendor
  FROM public.vendors
  WHERE id = p_vendor_id;

  IF NOT FOUND
     OR v_vendor.approval_status <> 'approved'
     OR v_vendor.is_active = false
     OR v_vendor.is_open = false THEN
    RAISE EXCEPTION 'Vendor is unavailable or closed' USING ERRCODE = '22023';
  END IF;

  IF p_fulfillment_mode = 'delivery' THEN
    IF p_campus_location_id IS NULL THEN
      RAISE EXCEPTION 'campus_location_id is required for delivery orders' USING ERRCODE = '22023';
    END IF;

    SELECT
      cl.id,
      cl.zone_id,
      cl.name,
      cl.lat,
      cl.lng,
      dz.delivery_fee_pesewas
    INTO v_location
    FROM public.campus_locations AS cl
    JOIN public.delivery_zones AS dz ON dz.id = cl.zone_id
    WHERE cl.id = p_campus_location_id
      AND cl.is_active = true
      AND dz.is_active = true;

    IF NOT FOUND THEN
      RAISE EXCEPTION 'Invalid or inactive campus_location_id' USING ERRCODE = '22023';
    END IF;

    v_delivery_fee := v_location.delivery_fee_pesewas;
    v_campus_location_id := v_location.id;
    v_delivery_zone_id := v_location.zone_id;
    v_delivery_location_name := v_location.name;
    v_delivery_lat := v_location.lat;
    v_delivery_lng := v_location.lng;
  ELSE
    v_delivery_fee := 0;
  END IF;

  IF p_items IS NULL OR jsonb_typeof(p_items) <> 'array' OR jsonb_array_length(p_items) = 0 THEN
    RAISE EXCEPTION 'Order must contain at least one item' USING ERRCODE = '22023';
  END IF;

  -- Pass 1: Validate every item, option group bounds, and compute authoritative subtotal
  FOR v_item_json IN
    SELECT elem FROM jsonb_array_elements(p_items) AS elem
  LOOP
    IF jsonb_typeof(v_item_json) <> 'object' THEN
      RAISE EXCEPTION 'Each order item must be a JSON object' USING ERRCODE = '22023';
    END IF;

    v_menu_item_id := NULLIF(trim(COALESCE(v_item_json ->> 'menu_item_id', '')), '')::bigint;
    v_quantity := COALESCE(NULLIF(trim(COALESCE(v_item_json ->> 'quantity', '')), '')::integer, 0);

    IF v_menu_item_id IS NULL OR v_quantity < 1 THEN
      RAISE EXCEPTION 'Each order item requires a valid menu_item_id and quantity >= 1' USING ERRCODE = '22023';
    END IF;

    SELECT * INTO v_menu_item
    FROM public.menu_items
    WHERE id = v_menu_item_id
      AND vendor_id = p_vendor_id
      AND is_available = true;

    IF NOT FOUND THEN
      RAISE EXCEPTION 'Menu item % is unavailable or does not belong to vendor %', v_menu_item_id, p_vendor_id
        USING ERRCODE = '22023';
    END IF;

    v_option_ids_json := COALESCE(v_item_json -> 'option_ids', '[]'::jsonb);
    IF jsonb_typeof(v_option_ids_json) = 'null' THEN
      v_option_ids_json := '[]'::jsonb;
    ELSIF jsonb_typeof(v_option_ids_json) <> 'array' THEN
      RAISE EXCEPTION 'option_ids must be a JSON array' USING ERRCODE = '22023';
    END IF;

    SELECT COALESCE(array_agg(opt_text::bigint), '{}'::bigint[])
    INTO v_option_ids
    FROM jsonb_array_elements_text(v_option_ids_json) AS opt_text;

    SELECT count(DISTINCT opt_id)::integer
    INTO v_unique_opt_count
    FROM unnest(v_option_ids) AS opt_id;

    IF v_unique_opt_count <> COALESCE(cardinality(v_option_ids), 0) THEN
      RAISE EXCEPTION 'Duplicate option_ids are not allowed on a single order item' USING ERRCODE = '22023';
    END IF;

    SELECT
      count(*)::integer,
      COALESCE(sum(io.price_delta_pesewas), 0)::integer,
      COALESCE(
        jsonb_agg(
          jsonb_build_object(
            'option_group_name', iog.name,
            'option_name', io.name,
            'price_delta_pesewas', io.price_delta_pesewas
          )
          ORDER BY iog.sort_order, io.sort_order, io.id
        ),
        '[]'::jsonb
      )
    INTO v_valid_opt_count, v_options_delta, v_options_snapshot
    FROM public.item_options AS io
    JOIN public.item_option_groups AS iog ON iog.id = io.option_group_id
    WHERE io.id = ANY(v_option_ids)
      AND io.is_available = true
      AND iog.menu_item_id = v_menu_item_id;

    IF v_valid_opt_count <> COALESCE(cardinality(v_option_ids), 0) THEN
      RAISE EXCEPTION 'One or more selected options are unavailable or do not belong to menu item %', v_menu_item_id
        USING ERRCODE = '22023';
    END IF;

    FOR v_group IN
      SELECT
        iog.id,
        iog.name,
        iog.is_required,
        iog.min_select,
        iog.max_select,
        (
          SELECT count(*)::integer
          FROM public.item_options AS io
          WHERE io.option_group_id = iog.id
            AND io.id = ANY(v_option_ids)
        ) AS selected_count
      FROM public.item_option_groups AS iog
      WHERE iog.menu_item_id = v_menu_item_id
    LOOP
      v_required_min := GREATEST(v_group.min_select, CASE WHEN v_group.is_required THEN 1 ELSE 0 END);
      IF v_group.selected_count < v_required_min OR v_group.selected_count > v_group.max_select THEN
        RAISE EXCEPTION 'Invalid selection count for option group "%" on item %', v_group.name, v_menu_item.name
          USING ERRCODE = '22023';
      END IF;
    END LOOP;

    v_special_instructions := NULLIF(trim(COALESCE(v_item_json ->> 'special_instructions', '')), '');
    v_unit_price := v_menu_item.price_pesewas + v_options_delta;
    v_line_total := v_unit_price * v_quantity;
    v_subtotal := v_subtotal + v_line_total;

    v_item_snapshots := v_item_snapshots || jsonb_build_array(
      jsonb_build_object(
        'menu_item_id', v_menu_item.id,
        'item_name', v_menu_item.name,
        'unit_price_pesewas', v_unit_price,
        'quantity', v_quantity,
        'line_total_pesewas', v_line_total,
        'special_instructions', v_special_instructions,
        'options', v_options_snapshot
      )
    );
  END LOOP;

  IF v_subtotal < v_vendor.min_order_pesewas THEN
    RAISE EXCEPTION 'Order subtotal (% pesewas) is below vendor minimum (% pesewas)', v_subtotal, v_vendor.min_order_pesewas
      USING ERRCODE = '22023';
  END IF;

  v_service_fee := v_settings.service_fee_pesewas;
  v_total := v_subtotal + v_delivery_fee + v_service_fee;

  IF p_payment_method = 'cod' AND v_total > v_settings.max_cod_order_pesewas THEN
    RAISE EXCEPTION 'COD order total (% pesewas) exceeds max_cod_order_pesewas (% pesewas)', v_total, v_settings.max_cod_order_pesewas
      USING ERRCODE = '22023';
  END IF;

  v_commission_bps := COALESCE(v_vendor.commission_bps, v_settings.default_commission_bps);
  v_commission_pesewas := round((v_subtotal::numeric * v_commission_bps::numeric) / 10000.0)::integer;
  v_vendor_net_pesewas := v_subtotal - v_commission_pesewas;
  v_rider_payout_pesewas := CASE
    WHEN p_fulfillment_mode = 'delivery' THEN round((v_delivery_fee::numeric * v_settings.rider_pay_share_bps::numeric) / 10000.0)::integer
    ELSE 0
  END;

  v_initial_status := CASE WHEN p_payment_method = 'cod' THEN 'placed' ELSE 'pending_payment' END;
  v_placed_at := CASE WHEN p_payment_method = 'cod' THEN now() ELSE NULL END;

  INSERT INTO public.orders (
    customer_id,
    vendor_id,
    fulfillment_mode,
    payment_method,
    payment_status,
    status,
    campus_location_id,
    delivery_zone_id,
    delivery_location_name,
    delivery_notes,
    delivery_lat,
    delivery_lng,
    subtotal_pesewas,
    delivery_fee_pesewas,
    service_fee_pesewas,
    total_pesewas,
    commission_bps,
    commission_pesewas,
    vendor_net_pesewas,
    rider_payout_pesewas,
    placed_at
  )
  VALUES (
    v_uid,
    p_vendor_id,
    p_fulfillment_mode,
    p_payment_method,
    'pending',
    v_initial_status,
    v_campus_location_id,
    v_delivery_zone_id,
    v_delivery_location_name,
    v_clean_notes,
    v_delivery_lat,
    v_delivery_lng,
    v_subtotal,
    v_delivery_fee,
    v_service_fee,
    v_total,
    v_commission_bps,
    v_commission_pesewas,
    v_vendor_net_pesewas,
    v_rider_payout_pesewas,
    v_placed_at
  )
  RETURNING * INTO v_order;

  v_rand_bytes := extensions.gen_random_bytes(2);
  v_delivery_code := lpad((((get_byte(v_rand_bytes, 0) << 8) + get_byte(v_rand_bytes, 1)) % 10000)::text, 4, '0');

  INSERT INTO public.order_secrets (order_id, delivery_code)
  VALUES (v_order.id, v_delivery_code);

  -- Pass 2: Persist order_items and order_item_options from materialized Pass 1 snapshots
  FOR v_item_snap IN
    SELECT elem FROM jsonb_array_elements(v_item_snapshots) AS elem
  LOOP
    INSERT INTO public.order_items (
      order_id,
      menu_item_id,
      item_name,
      unit_price_pesewas,
      quantity,
      line_total_pesewas,
      special_instructions
    )
    VALUES (
      v_order.id,
      (v_item_snap ->> 'menu_item_id')::bigint,
      v_item_snap ->> 'item_name',
      (v_item_snap ->> 'unit_price_pesewas')::integer,
      (v_item_snap ->> 'quantity')::integer,
      (v_item_snap ->> 'line_total_pesewas')::integer,
      NULLIF(v_item_snap ->> 'special_instructions', '')
    )
    RETURNING id INTO v_order_item_id;

    INSERT INTO public.order_item_options (
      order_item_id,
      option_group_name,
      option_name,
      price_delta_pesewas
    )
    SELECT
      v_order_item_id,
      opt ->> 'option_group_name',
      opt ->> 'option_name',
      (opt ->> 'price_delta_pesewas')::integer
    FROM jsonb_array_elements(v_item_snap -> 'options') AS opt;
  END LOOP;

  INSERT INTO public.order_events (
    order_id,
    actor_id,
    actor_role,
    event_type,
    from_status,
    to_status,
    metadata
  )
  VALUES (
    v_order.id,
    v_uid,
    'customer',
    'order_created',
    NULL,
    v_order.status,
    jsonb_build_object(
      'fulfillment_mode', v_order.fulfillment_mode,
      'payment_method', v_order.payment_method,
      'total_pesewas', v_order.total_pesewas
    )
  );

  RETURN jsonb_build_object(
    'order_id', v_order.id,
    'order_code', v_order.order_code,
    'total_pesewas', v_order.total_pesewas,
    'status', v_order.status,
    'payment_method', v_order.payment_method
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.customer_cancel_order(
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
  v_prev_status text;
  v_reason text := NULLIF(trim(COALESCE(p_reason, '')), '');
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.customer_id <> v_uid THEN
    RAISE EXCEPTION 'Only the ordering customer can cancel this order' USING ERRCODE = '42501';
  END IF;

  IF v_order.status NOT IN ('pending_payment', 'payment_failed', 'placed') THEN
    RAISE EXCEPTION 'Order cannot be cancelled by customer in status %', v_order.status USING ERRCODE = '22023';
  END IF;

  v_prev_status := v_order.status;

  UPDATE public.orders
  SET
    status = 'cancelled',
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
    'customer',
    'order_cancelled',
    v_prev_status,
    'cancelled',
    jsonb_build_object('reason', v_reason)
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.vendor_respond_order(
  p_order_id bigint,
  p_accept boolean,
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

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF NOT private.is_vendor_staff(v_order.vendor_id) THEN
    RAISE EXCEPTION 'Vendor staff access required' USING ERRCODE = '42501';
  END IF;

  IF v_order.status <> 'placed' THEN
    RAISE EXCEPTION 'Vendor can only respond to orders in placed status (current: %)', v_order.status
      USING ERRCODE = '22023';
  END IF;

  IF p_accept IS NULL THEN
    RAISE EXCEPTION 'p_accept must not be null' USING ERRCODE = '22023';
  END IF;

  IF p_accept IS TRUE THEN
    UPDATE public.orders
    SET
      status = 'accepted',
      accepted_at = now()
    WHERE id = p_order_id
    RETURNING * INTO v_order;

    INSERT INTO public.order_events (
      order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
    )
    VALUES (
      v_order.id, v_uid, 'vendor', 'vendor_accepted', 'placed', 'accepted', '{}'::jsonb
    );
  ELSE
    UPDATE public.orders
    SET
      status = 'cancelled',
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
      'vendor',
      'vendor_rejected',
      'placed',
      'cancelled',
      jsonb_build_object('reason', v_reason)
    );
  END IF;

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.vendor_update_order_status(
  p_order_id bigint,
  p_next_status text
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_order public.orders;
  v_prev_status text;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF NOT private.is_vendor_staff(v_order.vendor_id) THEN
    RAISE EXCEPTION 'Vendor staff access required' USING ERRCODE = '42501';
  END IF;

  v_prev_status := v_order.status;

  IF p_next_status IS NULL OR NOT (
    (v_prev_status = 'accepted' AND p_next_status = 'preparing')
    OR (v_prev_status = 'preparing' AND p_next_status = 'ready_for_pickup')
  ) THEN
    RAISE EXCEPTION 'Invalid vendor status transition from % to %', v_prev_status, p_next_status
      USING ERRCODE = '22023';
  END IF;

  UPDATE public.orders
  SET
    status = p_next_status,
    preparing_at = CASE WHEN p_next_status = 'preparing' THEN now() ELSE preparing_at END,
    ready_at = CASE WHEN p_next_status = 'ready_for_pickup' THEN now() ELSE ready_at END
  WHERE id = p_order_id
  RETURNING * INTO v_order;

  INSERT INTO public.order_events (
    order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
  )
  VALUES (
    v_order.id, v_uid, 'vendor', 'vendor_status_updated', v_prev_status, p_next_status, '{}'::jsonb
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.vendor_cancel_order(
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
  v_order public.orders;
  v_prev_status text;
  v_prev_rider uuid;
  v_reason text := NULLIF(trim(COALESCE(p_reason, '')), '');
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF NOT private.is_vendor_staff(v_order.vendor_id) THEN
    RAISE EXCEPTION 'Vendor staff access required' USING ERRCODE = '42501';
  END IF;

  IF v_order.status NOT IN ('accepted', 'preparing') THEN
    RAISE EXCEPTION 'Vendor cannot cancel order in status %', v_order.status USING ERRCODE = '22023';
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
    'vendor',
    'vendor_cancelled',
    v_prev_status,
    'cancelled',
    jsonb_build_object('reason', v_reason, 'unassigned_rider_id', v_prev_rider)
  );

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.get_order_tracking_details(
  p_order_id bigint
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_order public.orders;
  v_rider_profile public.rider_profiles;
  v_rider_user public.profiles;
  v_show_live_rider boolean;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.customer_id <> v_uid AND NOT private.is_admin() THEN
    RAISE EXCEPTION 'Access denied for order tracking details' USING ERRCODE = '42501';
  END IF;

  IF v_order.rider_id IS NOT NULL THEN
    SELECT * INTO v_rider_user
    FROM public.profiles
    WHERE id = v_order.rider_id;

    SELECT * INTO v_rider_profile
    FROM public.rider_profiles
    WHERE user_id = v_order.rider_id;
  END IF;

  v_show_live_rider := (
    v_order.rider_id IS NOT NULL
    AND v_order.status NOT IN ('delivered', 'cancelled')
  );

  RETURN jsonb_build_object(
    'order_id', v_order.id,
    'order_code', v_order.order_code,
    'status', v_order.status,
    'fulfillment_mode', v_order.fulfillment_mode,
    'rider_assigned', (v_order.rider_id IS NOT NULL),
    'first_name', CASE
      WHEN v_order.rider_id IS NULL THEN NULL
      ELSE NULLIF(split_part(trim(COALESCE(v_rider_user.full_name, '')), ' ', 1), '')
    END,
    'phone', CASE WHEN v_show_live_rider THEN v_rider_user.phone ELSE NULL END,
    'vehicle_type', CASE WHEN v_order.rider_id IS NULL THEN NULL ELSE v_rider_profile.vehicle_type END,
    'current_lat', CASE WHEN v_show_live_rider THEN v_rider_profile.current_lat ELSE NULL END,
    'current_lng', CASE WHEN v_show_live_rider THEN v_rider_profile.current_lng ELSE NULL END,
    'last_location_at', CASE WHEN v_show_live_rider THEN v_rider_profile.last_location_at ELSE NULL END
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.get_active_order_contact(
  p_order_id bigint
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_order public.orders;
  v_customer public.profiles;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.status NOT IN ('placed', 'accepted', 'preparing', 'ready_for_pickup', 'picked_up') THEN
    RAISE EXCEPTION 'Contact details are only available for active orders' USING ERRCODE = '42501';
  END IF;

  IF NOT (
    COALESCE(private.is_vendor_staff(v_order.vendor_id), false)
    OR (v_order.rider_id IS NOT NULL AND v_order.rider_id = v_uid)
  ) THEN
    RAISE EXCEPTION 'Access denied for order contact details' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_customer
  FROM public.profiles
  WHERE id = v_order.customer_id;

  RETURN jsonb_build_object(
    'order_id', v_order.id,
    'first_name', NULLIF(split_part(trim(COALESCE(v_customer.full_name, '')), ' ', 1), ''),
    'phone', v_customer.phone
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.internal_confirm_momo_payment(
  p_reference text,
  p_payload jsonb
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_payment public.payments;
  v_order public.orders;
  v_prev_status text;
BEGIN
  IF current_user NOT IN ('postgres', 'supabase_admin', 'service_role')
     AND COALESCE(current_setting('role', true), '') <> 'service_role' THEN
    RAISE EXCEPTION 'Service role required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_payment
  FROM public.payments
  WHERE reference = p_reference
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Payment reference not found: %', p_reference USING ERRCODE = 'P0002';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = v_payment.order_id
  FOR UPDATE;

  IF v_payment.status <> 'success' THEN
    UPDATE public.payments
    SET
      status = 'success',
      provider_payload = p_payload,
      paid_at = COALESCE(paid_at, now())
    WHERE id = v_payment.id;
  END IF;

  IF v_order.status IN ('pending_payment', 'payment_failed') THEN
    v_prev_status := v_order.status;

    UPDATE public.orders
    SET
      status = 'placed',
      payment_status = 'paid',
      placed_at = COALESCE(placed_at, now())
    WHERE id = v_order.id
    RETURNING * INTO v_order;

    INSERT INTO public.order_events (
      order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
    )
    VALUES (
      v_order.id,
      v_order.customer_id,
      'system',
      'payment_confirmed',
      v_prev_status,
      'placed',
      jsonb_build_object('reference', p_reference)
    );
  ELSIF v_order.status = 'cancelled'
     AND v_order.payment_method = 'momo'
     AND v_order.payment_status NOT IN ('refund_pending', 'refunded') THEN
    UPDATE public.orders
    SET payment_status = 'refund_pending'
    WHERE id = v_order.id
    RETURNING * INTO v_order;

    INSERT INTO public.order_events (
      order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
    )
    VALUES (
      v_order.id,
      v_order.customer_id,
      'system',
      'late_payment_refund_pending',
      'cancelled',
      'cancelled',
      jsonb_build_object('reference', p_reference)
    );
  END IF;

  RETURN v_order;
END;
$$;

CREATE OR REPLACE FUNCTION public.internal_fail_momo_payment(
  p_reference text,
  p_payload jsonb
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_payment public.payments;
  v_order public.orders;
  v_prev_status text;
BEGIN
  IF current_user NOT IN ('postgres', 'supabase_admin', 'service_role')
     AND COALESCE(current_setting('role', true), '') <> 'service_role' THEN
    RAISE EXCEPTION 'Service role required' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_payment
  FROM public.payments
  WHERE reference = p_reference
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Payment reference not found: %', p_reference USING ERRCODE = 'P0002';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = v_payment.order_id
  FOR UPDATE;

  IF v_payment.status = 'success'
     OR v_order.payment_status = 'paid'
     OR v_order.status NOT IN ('pending_payment', 'payment_failed') THEN
    RETURN v_order;
  END IF;

  IF v_payment.status <> 'failed' THEN
    UPDATE public.payments
    SET
      status = 'failed',
      provider_payload = p_payload
    WHERE id = v_payment.id;
  END IF;

  IF v_order.status = 'pending_payment' OR v_order.payment_status <> 'failed' THEN
    v_prev_status := v_order.status;

    UPDATE public.orders
    SET
      status = 'payment_failed',
      payment_status = 'failed'
    WHERE id = v_order.id
    RETURNING * INTO v_order;

    INSERT INTO public.order_events (
      order_id, actor_id, actor_role, event_type, from_status, to_status, metadata
    )
    VALUES (
      v_order.id,
      v_order.customer_id,
      'system',
      'payment_failed',
      v_prev_status,
      'payment_failed',
      jsonb_build_object('reference', p_reference)
    );
  END IF;

  RETURN v_order;
END;
$$;

-- 9. Function Execute Grants & Revokes
REVOKE ALL ON FUNCTION public.create_order(bigint, text, text, bigint, text, text, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_order(bigint, text, text, bigint, text, text, jsonb) TO authenticated;

REVOKE ALL ON FUNCTION public.customer_cancel_order(bigint, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.customer_cancel_order(bigint, text) TO authenticated;

REVOKE ALL ON FUNCTION public.vendor_respond_order(bigint, boolean, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.vendor_respond_order(bigint, boolean, text) TO authenticated;

REVOKE ALL ON FUNCTION public.vendor_update_order_status(bigint, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.vendor_update_order_status(bigint, text) TO authenticated;

REVOKE ALL ON FUNCTION public.vendor_cancel_order(bigint, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.vendor_cancel_order(bigint, text) TO authenticated;

REVOKE ALL ON FUNCTION public.get_order_tracking_details(bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_order_tracking_details(bigint) TO authenticated;

REVOKE ALL ON FUNCTION public.get_active_order_contact(bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_active_order_contact(bigint) TO authenticated;

REVOKE ALL ON FUNCTION public.internal_confirm_momo_payment(text, jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.internal_confirm_momo_payment(text, jsonb) TO service_role;

REVOKE ALL ON FUNCTION public.internal_fail_momo_payment(text, jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.internal_fail_momo_payment(text, jsonb) TO service_role;
