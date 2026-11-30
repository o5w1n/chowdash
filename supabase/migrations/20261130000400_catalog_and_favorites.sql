-- Menu categories, menu items, item option groups, item options,
-- customer favorites, FK indexes, updated_at trigger, and RLS isolation policies.

-- 1. Menu Categories
CREATE TABLE public.menu_categories (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  vendor_id bigint NOT NULL REFERENCES public.vendors(id) ON DELETE CASCADE,
  name text NOT NULL,
  sort_order integer NOT NULL DEFAULT 0,
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX menu_categories_vendor_id_idx ON public.menu_categories (vendor_id);

-- 2. Menu Items
CREATE TABLE public.menu_items (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  vendor_id bigint NOT NULL REFERENCES public.vendors(id) ON DELETE CASCADE,
  category_id bigint REFERENCES public.menu_categories(id) ON DELETE SET NULL,
  name text NOT NULL,
  description text,
  image_url text,
  price_pesewas integer NOT NULL CHECK (price_pesewas >= 0),
  is_popular boolean NOT NULL DEFAULT false,
  is_available boolean NOT NULL DEFAULT true,
  sort_order integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX menu_items_vendor_category_idx ON public.menu_items (vendor_id, category_id);
CREATE INDEX menu_items_category_id_idx ON public.menu_items (category_id);

CREATE TRIGGER set_menu_items_updated_at
  BEFORE UPDATE ON public.menu_items
  FOR EACH ROW
  EXECUTE FUNCTION private.set_updated_at();

-- 3. Item Option Groups
CREATE TABLE public.item_option_groups (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  menu_item_id bigint NOT NULL REFERENCES public.menu_items(id) ON DELETE CASCADE,
  name text NOT NULL,
  is_required boolean NOT NULL DEFAULT false,
  min_select integer NOT NULL DEFAULT 0,
  max_select integer NOT NULL DEFAULT 1,
  sort_order integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT item_option_groups_select_bounds_chk CHECK (
    min_select >= 0 AND max_select >= min_select AND max_select >= 1
  )
);

CREATE INDEX item_option_groups_menu_item_id_idx ON public.item_option_groups (menu_item_id);

-- 4. Item Options
CREATE TABLE public.item_options (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  option_group_id bigint NOT NULL REFERENCES public.item_option_groups(id) ON DELETE CASCADE,
  name text NOT NULL,
  price_delta_pesewas integer NOT NULL DEFAULT 0 CHECK (price_delta_pesewas >= 0),
  is_default boolean NOT NULL DEFAULT false,
  is_available boolean NOT NULL DEFAULT true,
  sort_order integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX item_options_option_group_id_idx ON public.item_options (option_group_id);

-- 5. Customer Favorites
CREATE TABLE public.favorites (
  customer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  vendor_id bigint NOT NULL REFERENCES public.vendors(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (customer_id, vendor_id)
);

CREATE INDEX favorites_vendor_id_idx ON public.favorites (vendor_id);

-- 6. Row-Level Security Policies
ALTER TABLE public.menu_categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.menu_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.item_option_groups ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.item_options ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.favorites ENABLE ROW LEVEL SECURITY;

-- menu_categories: public active/approved read, staff own CRUD, admin full CRUD
CREATE POLICY "menu_categories_select_public"
  ON public.menu_categories
  FOR SELECT
  TO anon, authenticated
  USING (
    is_active = true
    AND EXISTS (
      SELECT 1
      FROM public.vendors AS v
      WHERE v.id = menu_categories.vendor_id
        AND v.is_active = true
        AND v.approval_status = 'approved'
    )
  );

CREATE POLICY "menu_categories_select_staff"
  ON public.menu_categories
  FOR SELECT
  TO authenticated
  USING (private.is_vendor_staff(vendor_id));

CREATE POLICY "menu_categories_select_admin"
  ON public.menu_categories
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "menu_categories_insert_staff"
  ON public.menu_categories
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_vendor_staff(vendor_id));

CREATE POLICY "menu_categories_insert_admin"
  ON public.menu_categories
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "menu_categories_update_staff"
  ON public.menu_categories
  FOR UPDATE
  TO authenticated
  USING (private.is_vendor_staff(vendor_id))
  WITH CHECK (private.is_vendor_staff(vendor_id));

CREATE POLICY "menu_categories_update_admin"
  ON public.menu_categories
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "menu_categories_delete_staff"
  ON public.menu_categories
  FOR DELETE
  TO authenticated
  USING (private.is_vendor_staff(vendor_id));

CREATE POLICY "menu_categories_delete_admin"
  ON public.menu_categories
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- menu_items: public active/approved read, staff own CRUD (category must belong to same vendor), admin full CRUD
CREATE POLICY "menu_items_select_public"
  ON public.menu_items
  FOR SELECT
  TO anon, authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.vendors AS v
      WHERE v.id = menu_items.vendor_id
        AND v.is_active = true
        AND v.approval_status = 'approved'
    )
  );

CREATE POLICY "menu_items_select_staff"
  ON public.menu_items
  FOR SELECT
  TO authenticated
  USING (private.is_vendor_staff(vendor_id));

CREATE POLICY "menu_items_select_admin"
  ON public.menu_items
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "menu_items_insert_staff"
  ON public.menu_items
  FOR INSERT
  TO authenticated
  WITH CHECK (
    private.is_vendor_staff(vendor_id)
    AND (
      category_id IS NULL
      OR EXISTS (
        SELECT 1
        FROM public.menu_categories AS mc
        WHERE mc.id = menu_items.category_id
          AND mc.vendor_id = menu_items.vendor_id
      )
    )
  );

CREATE POLICY "menu_items_insert_admin"
  ON public.menu_items
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "menu_items_update_staff"
  ON public.menu_items
  FOR UPDATE
  TO authenticated
  USING (private.is_vendor_staff(vendor_id))
  WITH CHECK (
    private.is_vendor_staff(vendor_id)
    AND (
      category_id IS NULL
      OR EXISTS (
        SELECT 1
        FROM public.menu_categories AS mc
        WHERE mc.id = menu_items.category_id
          AND mc.vendor_id = menu_items.vendor_id
      )
    )
  );

CREATE POLICY "menu_items_update_admin"
  ON public.menu_items
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "menu_items_delete_staff"
  ON public.menu_items
  FOR DELETE
  TO authenticated
  USING (private.is_vendor_staff(vendor_id));

CREATE POLICY "menu_items_delete_admin"
  ON public.menu_items
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- item_option_groups: public active/approved read, staff own CRUD via menu_items, admin full CRUD
CREATE POLICY "item_option_groups_select_public"
  ON public.item_option_groups
  FOR SELECT
  TO anon, authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.menu_items AS mi
      JOIN public.vendors AS v ON v.id = mi.vendor_id
      WHERE mi.id = item_option_groups.menu_item_id
        AND v.is_active = true
        AND v.approval_status = 'approved'
    )
  );

CREATE POLICY "item_option_groups_select_staff"
  ON public.item_option_groups
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.menu_items AS mi
      WHERE mi.id = item_option_groups.menu_item_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  );

CREATE POLICY "item_option_groups_select_admin"
  ON public.item_option_groups
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "item_option_groups_insert_staff"
  ON public.item_option_groups
  FOR INSERT
  TO authenticated
  WITH CHECK (
    EXISTS (
      SELECT 1
      FROM public.menu_items AS mi
      WHERE mi.id = item_option_groups.menu_item_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  );

CREATE POLICY "item_option_groups_insert_admin"
  ON public.item_option_groups
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "item_option_groups_update_staff"
  ON public.item_option_groups
  FOR UPDATE
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.menu_items AS mi
      WHERE mi.id = item_option_groups.menu_item_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  )
  WITH CHECK (
    EXISTS (
      SELECT 1
      FROM public.menu_items AS mi
      WHERE mi.id = item_option_groups.menu_item_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  );

CREATE POLICY "item_option_groups_update_admin"
  ON public.item_option_groups
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "item_option_groups_delete_staff"
  ON public.item_option_groups
  FOR DELETE
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.menu_items AS mi
      WHERE mi.id = item_option_groups.menu_item_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  );

CREATE POLICY "item_option_groups_delete_admin"
  ON public.item_option_groups
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- item_options: public active/approved read, staff own CRUD via item_option_groups -> menu_items, admin full CRUD
CREATE POLICY "item_options_select_public"
  ON public.item_options
  FOR SELECT
  TO anon, authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.item_option_groups AS iog
      JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
      JOIN public.vendors AS v ON v.id = mi.vendor_id
      WHERE iog.id = item_options.option_group_id
        AND v.is_active = true
        AND v.approval_status = 'approved'
    )
  );

CREATE POLICY "item_options_select_staff"
  ON public.item_options
  FOR SELECT
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.item_option_groups AS iog
      JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
      WHERE iog.id = item_options.option_group_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  );

CREATE POLICY "item_options_select_admin"
  ON public.item_options
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "item_options_insert_staff"
  ON public.item_options
  FOR INSERT
  TO authenticated
  WITH CHECK (
    EXISTS (
      SELECT 1
      FROM public.item_option_groups AS iog
      JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
      WHERE iog.id = item_options.option_group_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  );

CREATE POLICY "item_options_insert_admin"
  ON public.item_options
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "item_options_update_staff"
  ON public.item_options
  FOR UPDATE
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.item_option_groups AS iog
      JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
      WHERE iog.id = item_options.option_group_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  )
  WITH CHECK (
    EXISTS (
      SELECT 1
      FROM public.item_option_groups AS iog
      JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
      WHERE iog.id = item_options.option_group_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  );

CREATE POLICY "item_options_update_admin"
  ON public.item_options
  FOR UPDATE
  TO authenticated
  USING (private.is_admin())
  WITH CHECK (private.is_admin());

CREATE POLICY "item_options_delete_staff"
  ON public.item_options
  FOR DELETE
  TO authenticated
  USING (
    EXISTS (
      SELECT 1
      FROM public.item_option_groups AS iog
      JOIN public.menu_items AS mi ON mi.id = iog.menu_item_id
      WHERE iog.id = item_options.option_group_id
        AND private.is_vendor_staff(mi.vendor_id)
    )
  );

CREATE POLICY "item_options_delete_admin"
  ON public.item_options
  FOR DELETE
  TO authenticated
  USING (private.is_admin());

-- favorites: customers manage only their own favorites, admin full access, no anon access
CREATE POLICY "favorites_select_own"
  ON public.favorites
  FOR SELECT
  TO authenticated
  USING (customer_id = (SELECT auth.uid()));

CREATE POLICY "favorites_select_admin"
  ON public.favorites
  FOR SELECT
  TO authenticated
  USING (private.is_admin());

CREATE POLICY "favorites_insert_own"
  ON public.favorites
  FOR INSERT
  TO authenticated
  WITH CHECK (customer_id = (SELECT auth.uid()));

CREATE POLICY "favorites_insert_admin"
  ON public.favorites
  FOR INSERT
  TO authenticated
  WITH CHECK (private.is_admin());

CREATE POLICY "favorites_delete_own"
  ON public.favorites
  FOR DELETE
  TO authenticated
  USING (customer_id = (SELECT auth.uid()));

CREATE POLICY "favorites_delete_admin"
  ON public.favorites
  FOR DELETE
  TO authenticated
  USING (private.is_admin());
