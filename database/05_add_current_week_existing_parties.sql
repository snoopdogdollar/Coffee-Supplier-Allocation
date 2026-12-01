-- Append synthetic current-week supply/demands using EXISTING business records.
-- Intended for the local coffee DEMO/development database, not an empty database.
-- Does not create/edit/delete shops, suppliers, products or supplier-product links.
-- Existing current-week supply and demands are preserved, including commitments.
-- New declared quantities/prices copy the last prior-week declaration per offering.
-- These are NEW demo declarations, not carry-over of unused historical balances.
-- One missing current-week demand per shop copies its latest eligible prior demand.
-- No allocations/orders/reviews/scores are precreated. Repeat runs add nothing
-- once the missing records have been filled. Run the WHOLE file in pgAdmin.

BEGIN;
SET LOCAL search_path TO public, pg_catalog;
SET LOCAL TIME ZONE 'UTC';
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '35s';

-- Keep the existing catalog stable; take transactional tables in confirmation order.
LOCK TABLE coffee_shops, suppliers, coffee_products, supplier_products IN SHARE MODE;
LOCK TABLE demands, demand_items, supplier_weekly_supply IN SHARE ROW EXCLUSIVE MODE;

DO $weekly_demo$
DECLARE
    business_date DATE := (clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::DATE;
    target_year INT := EXTRACT(ISOYEAR FROM business_date)::INT;
    target_week INT := EXTRACT(WEEK FROM business_date)::INT;
    shops_before BIGINT;
    suppliers_before BIGINT;
    products_before BIGINT;
    offerings_before BIGINT;
    supply_added INT := 0;
    demands_added INT := 0;
    items_added INT := 0;
    inserted_items INT;
    new_demand_id BIGINT;
    source RECORD;
BEGIN
    IF inet_server_addr() IS NOT NULL
       AND inet_server_addr() NOT IN ('127.0.0.1'::INET, '::1'::INET) THEN
        RAISE EXCEPTION 'Stopped: this weekly demo script is restricted to the local PostgreSQL server.';
    END IF;
    SELECT count(*) INTO shops_before FROM coffee_shops;
    SELECT count(*) INTO suppliers_before FROM suppliers;
    SELECT count(*) INTO products_before FROM coffee_products;
    SELECT count(*) INTO offerings_before FROM supplier_products;
    IF shops_before = 0 OR suppliers_before = 0 THEN
        RAISE EXCEPTION 'Stopped: this script requires existing shops and suppliers. No business records were created.';
    END IF;

    -- Only active offerings with a positive prior declaration and no current row.
    FOR source IN
        SELECT sp.supplier_product_id, previous.initial_quantity, previous.unit_price
        FROM supplier_products sp
        JOIN suppliers s USING (supplier_id)
        JOIN coffee_products p USING (product_id)
        JOIN LATERAL (
            SELECT sw.initial_quantity, sw.unit_price
            FROM supplier_weekly_supply sw
            WHERE sw.supplier_product_id = sp.supplier_product_id
              AND (sw.year, sw.week) < (target_year, target_week)
            ORDER BY sw.year DESC, sw.week DESC, sw.supply_id DESC LIMIT 1
        ) previous ON true
        WHERE sp.is_active AND s.is_active AND p.is_active
          AND previous.initial_quantity > 0
          AND NOT EXISTS (
              SELECT 1 FROM supplier_weekly_supply current_supply
              WHERE current_supply.supplier_product_id = sp.supplier_product_id
                AND current_supply.year = target_year AND current_supply.week = target_week)
        ORDER BY sp.supplier_product_id
    LOOP
        INSERT INTO supplier_weekly_supply(supplier_product_id, year, week,
            initial_quantity, remaining_quantity, unit_price)
        VALUES (source.supplier_product_id, target_year, target_week,
            source.initial_quantity, source.initial_quantity, source.unit_price);
        supply_added := supply_added + 1;
    END LOOP;

    -- A shop that already has ANY demand for this week is left untouched.
    FOR source IN
        SELECT s.shop_id, previous.demand_id AS source_demand_id
        FROM coffee_shops s
        JOIN LATERAL (
            SELECT d.demand_id
            FROM demands d
            WHERE d.shop_id = s.shop_id
              AND (d.required_year, d.required_week) < (target_year, target_week)
              AND d.status <> 'CANCELLED'
              AND EXISTS (SELECT 1 FROM demand_items di JOIN coffee_products p USING(product_id)
                  WHERE di.demand_id = d.demand_id AND p.is_active)
            ORDER BY d.required_year DESC, d.required_week DESC, d.request_date DESC,
                d.demand_id DESC LIMIT 1
        ) previous ON true
        WHERE s.is_active AND NOT EXISTS (
            SELECT 1 FROM demands current_demand WHERE current_demand.shop_id = s.shop_id
              AND current_demand.required_year = target_year AND current_demand.required_week = target_week)
        ORDER BY s.shop_id
    LOOP
        INSERT INTO demands(shop_id, request_date, required_year, required_week, status, note)
        VALUES (source.shop_id, business_date, target_year, target_week, 'OPEN',
            format('WEEKLY-DEMO-v1 %s-W%s; copied requested quantities from demand %s',
                target_year, lpad(target_week::TEXT, 2, '0'), source.source_demand_id))
        RETURNING demand_id INTO new_demand_id;

        INSERT INTO demand_items(demand_id, product_id, quantity, note)
        SELECT new_demand_id, di.product_id, di.quantity,
            format('WEEKLY-DEMO-v1; source item %s; original quantities/units retained', di.demand_item_id)
        FROM demand_items di JOIN coffee_products p USING(product_id)
        WHERE di.demand_id = source.source_demand_id AND p.is_active
        ORDER BY di.demand_item_id;
        GET DIAGNOSTICS inserted_items = ROW_COUNT;
        IF inserted_items = 0 THEN RAISE EXCEPTION 'Stopped: source demand no longer has active product lines'; END IF;
        demands_added := demands_added + 1;
        items_added := items_added + inserted_items;
    END LOOP;

    IF shops_before <> (SELECT count(*) FROM coffee_shops)
       OR suppliers_before <> (SELECT count(*) FROM suppliers)
       OR products_before <> (SELECT count(*) FROM coffee_products)
       OR offerings_before <> (SELECT count(*) FROM supplier_products) THEN
        RAISE EXCEPTION 'Business record counts changed; rolling back';
    END IF;
    IF (target_year, target_week) <> (
        EXTRACT(ISOYEAR FROM clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::INT,
        EXTRACT(WEEK FROM clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::INT) THEN
        RAISE EXCEPTION 'Business week changed during preparation; rolling back';
    END IF;
    RAISE NOTICE 'Current ISO week %/%: added % supply rows, % demands, % items. Existing % shops and % suppliers retained.',
        target_week, target_year, supply_added, demands_added, items_added, shops_before, suppliers_before;
END
$weekly_demo$;

COMMIT;

-- Weekly totals are separated by product and unit; remaining is already net of allocation.
SELECT p.product_id, p.name, p.unit,
    coalesce(sum(sw.initial_quantity), 0) AS declared_quantity,
    coalesce(sum(sw.remaining_quantity), 0) AS remaining_quantity
FROM coffee_products p
LEFT JOIN supplier_products sp ON sp.product_id = p.product_id AND sp.is_active
LEFT JOIN suppliers s ON s.supplier_id = sp.supplier_id AND s.is_active
LEFT JOIN supplier_weekly_supply sw ON sw.supplier_product_id = sp.supplier_product_id
    AND s.supplier_id IS NOT NULL
    AND sw.year = EXTRACT(ISOYEAR FROM clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')
    AND sw.week = EXTRACT(WEEK FROM clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')
WHERE p.is_active
GROUP BY p.product_id, p.name, p.unit ORDER BY p.product_id;

SELECT shop_id, count(*) AS demand_count, status
FROM demands
WHERE required_year = EXTRACT(ISOYEAR FROM clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')
  AND required_week = EXTRACT(WEEK FROM clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')
GROUP BY shop_id, status ORDER BY shop_id, status;
