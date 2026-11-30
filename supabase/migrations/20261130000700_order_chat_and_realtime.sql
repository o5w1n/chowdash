-- In-app customer-rider order chat (order_messages), RLS policies,
-- send_order_message RPC, and supabase_realtime publication.

-- 1. Order Messages Table & Indexes
CREATE TABLE public.order_messages (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  order_id bigint NOT NULL REFERENCES public.orders(id) ON DELETE CASCADE,
  sender_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  sender_role text NOT NULL CHECK (sender_role IN ('customer', 'rider', 'admin')),
  body text NOT NULL CHECK (char_length(trim(body)) BETWEEN 1 AND 1000),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX order_messages_order_created_idx
  ON public.order_messages (order_id, created_at ASC);

CREATE INDEX order_messages_sender_id_idx
  ON public.order_messages (sender_id);

-- 2. Block Direct Client Writes & Enable RLS
REVOKE INSERT, UPDATE, DELETE ON public.order_messages FROM anon, authenticated;

ALTER TABLE public.order_messages ENABLE ROW LEVEL SECURITY;

-- Customer: SELECT messages for own orders (remains readable after delivered/cancelled)
CREATE POLICY "order_messages_select_customer"
  ON public.order_messages
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.orders AS o
      WHERE o.id = order_messages.order_id
        AND o.customer_id = (SELECT auth.uid())
    )
  );

-- Rider: SELECT messages ONLY while currently assigned (rider_id = uid); never open-pool
CREATE POLICY "order_messages_select_assigned_rider"
  ON public.order_messages
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.orders AS o
      WHERE o.id = order_messages.order_id
        AND o.rider_id = (SELECT auth.uid())
    )
  );

-- Admin: SELECT all order messages
CREATE POLICY "order_messages_select_admin"
  ON public.order_messages
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

-- 3. send_order_message RPC
CREATE OR REPLACE FUNCTION public.send_order_message(
  p_order_id bigint,
  p_body text
)
RETURNS public.order_messages
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := (SELECT auth.uid());
  v_clean_body text := trim(COALESCE(p_body, ''));
  v_order public.orders;
  v_sender_role text;
  v_message public.order_messages;
BEGIN
  IF v_uid IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  IF p_order_id IS NULL THEN
    RAISE EXCEPTION 'p_order_id is required' USING ERRCODE = '22023';
  END IF;

  IF char_length(v_clean_body) < 1 OR char_length(v_clean_body) > 1000 THEN
    RAISE EXCEPTION 'Message body must be between 1 and 1000 characters' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_order
  FROM public.orders
  WHERE id = p_order_id
  FOR SHARE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Order not found' USING ERRCODE = 'P0002';
  END IF;

  IF v_order.customer_id = v_uid THEN
    v_sender_role := 'customer';
  ELSIF v_order.rider_id IS NOT NULL AND v_order.rider_id = v_uid THEN
    v_sender_role := 'rider';
  ELSIF COALESCE(private.is_admin(), false) THEN
    v_sender_role := 'admin';
  ELSE
    RAISE EXCEPTION 'Not authorized to send messages on this order' USING ERRCODE = '42501';
  END IF;

  IF v_order.fulfillment_mode <> 'delivery' THEN
    RAISE EXCEPTION 'Order chat is only available for delivery orders' USING ERRCODE = '22023';
  END IF;

  IF v_order.rider_id IS NULL THEN
    RAISE EXCEPTION 'Order chat requires an assigned rider' USING ERRCODE = '22023';
  END IF;

  IF v_order.status NOT IN ('preparing', 'ready_for_pickup', 'picked_up') THEN
    RAISE EXCEPTION 'Order chat is read-only or unavailable in status %', v_order.status
      USING ERRCODE = '22023';
  END IF;

  INSERT INTO public.order_messages (
    order_id,
    sender_id,
    sender_role,
    body
  )
  VALUES (
    v_order.id,
    v_uid,
    v_sender_role,
    v_clean_body
  )
  RETURNING * INTO v_message;

  RETURN v_message;
END;
$$;

REVOKE ALL ON FUNCTION public.send_order_message(bigint, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.send_order_message(bigint, text) TO authenticated;

-- 4. Supabase Realtime Publication (idempotent)
DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1
    FROM pg_publication_tables
    WHERE pubname = 'supabase_realtime'
      AND schemaname = 'public'
      AND tablename = 'orders'
  ) THEN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.orders;
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM pg_publication_tables
    WHERE pubname = 'supabase_realtime'
      AND schemaname = 'public'
      AND tablename = 'order_messages'
  ) THEN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.order_messages;
  END IF;
END
$$;
