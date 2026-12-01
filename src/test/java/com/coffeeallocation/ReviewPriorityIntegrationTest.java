package com.coffeeallocation;

import com.coffeeallocation.config.DatabaseConnection;
import com.coffeeallocation.model.*;
import com.coffeeallocation.service.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.nio.file.*;
import java.sql.*;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Opt-in, fresh empty disposable coffee_priority_test only. Never reads application data. */
class ReviewPriorityIntegrationTest {
    @Test void persistedReviewsMatchingPreviewStalenessAndConcurrentConfirmation() throws Exception {
        assumeTrue("true".equals(System.getenv("COFFEE_PRIORITY_INTEGRATION")));
        try(var c=DatabaseConnection.getConnection()) {
            try(var s=c.createStatement();var r=s.executeQuery("SELECT current_database(),to_regclass('public.coffee_shops') IS NULL")) {
                assertTrue(r.next());assertEquals("coffee_priority_test",r.getString(1));assertTrue(r.getBoolean(2));
            }
            try(var s=c.createStatement()){s.execute(Files.readString(Path.of("database/01_schema.sql")));}
            long shop=id(c,"INSERT INTO coffee_shops(name) VALUES ('Priority shop') RETURNING shop_id");
            long product=id(c,"INSERT INTO coffee_products(name,unit) VALUES ('Priority coffee','kg') RETURNING product_id");
            LocalDate date;
            try(var s=c.createStatement();var r=s.executeQuery("SELECT (clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date")){r.next();date=r.getObject(1,LocalDate.class);}
            int year=date.get(IsoFields.WEEK_BASED_YEAR),week=date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
            long a=supplier(c,shop,product,"Unreviewed",0,false);
            long b=supplier(c,shop,product,"Qualified perfect",5,true);
            long limited=supplier(c,shop,product,"Four reviews",4,true);
            long d=supplier(c,shop,product,"Qualified quality only",5,false);
            var aSupply=liveSupply(a,product,date,"10");
            var bSupply=liveSupply(b,product,date,"5");
            var limitedSupply=liveSupply(limited,product,date,"10");
            var dSupply=liveSupply(d,product,date,"10");
            long demand=new DemandService().createOpenDemand(shop,date,year,week,null,
                    List.of(new NewDemandItem(product,new BigDecimal("6"),null)));
            long item=number(c,"SELECT demand_item_id FROM demand_items WHERE demand_id="+demand);
            var matching=new MatchingService().findForItem(item,year,week);
            assertEquals(List.of(b,d,a,limited),matching.getSupplies().stream().map(AvailableSupply::getSupplierId).toList());
            var preview=new SharedAllocationService().preview(year,week);
            assertEquals(List.of(bSupply,dSupply),new ArrayList<>(preview.getItems().getFirst().getAllocations().keySet()));
            // Duplicate, pending, pre-order and future reviews must not change eligible count.
            long historicalOrder=number(c,"SELECT MIN(order_id) FROM orders WHERE supplier_id="+b);
            review(c,historicalOrder,b,false,false,false,"2002-01-01");
            long pending=historyOrder(c,shop,b,"PENDING");review(c,pending,b,true,true,true,"2001-01-01");
            long early=historyOrder(c,shop,b,"COMPLETED");review(c,early,b,true,true,true,"1999-01-01");
            long future=historyOrder(c,shop,b,"COMPLETED");review(c,future,b,true,true,true,"2099-01-01");
            assertEquals(5,new MatchingService().findForItem(item,year,week).getSupplies().getFirst().getReviewPriority().reviewCount());
            // Same allocation plan, changed exact evidence: old approval must still fail atomically.
            long extra=historyOrder(c,shop,b,"COMPLETED");review(c,extra,b,false,false,false,"2001-01-01");
            long ordersBefore=number(c,"SELECT COUNT(*) FROM orders");
            assertThrows(IllegalStateException.class,()->new AllocationConfirmationService().confirm(year,week,preview));
            assertEquals(ordersBefore,number(c,"SELECT COUNT(*) FROM orders"));
            assertEquals(0,number(c,"SELECT COUNT(*) FROM allocations WHERE demand_item_id="+item));
            assertEquals(5,number(c,"SELECT remaining_quantity FROM supplier_weekly_supply WHERE supply_id="+bSupply));
            // The fifth valid review promotes only this supplier; others may remain unrated.
            long fifth=historyOrder(c,shop,limited,"COMPLETED");
            new SupplierReviewService().submit(shop,fifth,true,true,true,null);
            var updated=new SharedAllocationService().preview(year,week);
            assertEquals(Map.of(limitedSupply,new BigDecimal("6.00")),updated.getItems().getFirst().getAllocations());
            assertEquals(limited,new MatchingService().findForItem(item,year,week).getSupplies().getFirst().getSupplierId());
            // Concurrent confirmations of the same approval can commit only once.
            var start=new CountDownLatch(1);
            try(var workers=Executors.newFixedThreadPool(2)) {
                Callable<Boolean> confirm=()->{start.await();try {
                    return new AllocationConfirmationService().confirm(year,week,updated).allocatedItems()==1;
                } catch(IllegalStateException stale){return false;}
                  catch(SQLException conflict){if("40001".equals(conflict.getSQLState())||"40P01".equals(conflict.getSQLState()))return false;throw conflict;}};
                var first=workers.submit(confirm);var second=workers.submit(confirm);start.countDown();
                assertEquals(1,(first.get(30,TimeUnit.SECONDS)?1:0)+(second.get(30,TimeUnit.SECONDS)?1:0));
            }
            assertEquals(1,number(c,"SELECT COUNT(*) FROM allocations WHERE demand_item_id="+item));
            assertEquals(4,number(c,"SELECT remaining_quantity FROM supplier_weekly_supply WHERE supply_id="+limitedSupply));
            assertEquals(10,number(c,"SELECT remaining_quantity FROM supplier_weekly_supply WHERE supply_id="+aSupply));
            assertEquals(10,number(c,"SELECT remaining_quantity FROM supplier_weekly_supply WHERE supply_id="+dSupply));
            assertEquals(ordersBefore+1+1,number(c,"SELECT COUNT(*) FROM orders")); // fifth historical order + one confirmed order
            try(var s=c.createStatement();var r=s.executeQuery("SELECT status FROM demands WHERE demand_id="+demand)){r.next();assertEquals("ALLOCATED",r.getString(1));}
            try(var s=c.createStatement();var r=s.executeQuery("SELECT algorithm_version FROM recommendation_runs WHERE demand_item_id="+item)){r.next();assertEquals("price-review-shared-v2",r.getString(1));}
            assertEquals(0,number(c,"SELECT COUNT(*) FROM supplier_scores"));
            assertEquals(13,number(c,"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE'"));
        }
    }
    private static long liveSupply(long supplier,long product,LocalDate date,String quantity)throws Exception {
        long offering;
        try(var c=DatabaseConnection.getConnection()){offering=number(c,"SELECT supplier_product_id FROM supplier_products WHERE supplier_id="+supplier+" AND product_id="+product);}
        return new SupplierWeeklySupplyService(supplier).save(null,offering,date,new BigDecimal(quantity),new BigDecimal("100"));
    }
    private static long supplier(Connection c,long shop,long product,String name,int reviews,boolean perfect)throws Exception {
        long supplier=id(c,"INSERT INTO suppliers(name) VALUES (?) RETURNING supplier_id",name);
        long offering=id(c,"INSERT INTO supplier_products(supplier_id,product_id) VALUES (?,?) RETURNING supplier_product_id",supplier,product);
        long supply=id(c,"INSERT INTO supplier_weekly_supply(supplier_product_id,year,week,initial_quantity,remaining_quantity,unit_price) VALUES (?,2000,1,100,0,1) RETURNING supply_id",offering);
        long demand=id(c,"INSERT INTO demands(shop_id,required_year,required_week,status) VALUES (?,2000,1,'ALLOCATED') RETURNING demand_id",shop);
        long item=id(c,"INSERT INTO demand_items(demand_id,product_id,quantity) VALUES (?,?,100) RETURNING demand_item_id",demand,product);
        long run=id(c,"INSERT INTO recommendation_runs(demand_item_id,algorithm_version,status) VALUES (?,'fixture','CONFIRMED') RETURNING run_id",item);
        id(c,"INSERT INTO allocations(demand_item_id,supplier_id,run_id,supply_id,allocated_quantity,allocated_price,status) VALUES (?,?,?,?,100,1,'CONFIRMED') RETURNING allocation_id",item,supplier,run,supply);
        for(int i=0;i<reviews;i++){long order=historyOrder(c,shop,supplier,"COMPLETED");review(c,order,supplier,true,perfect,perfect,"2001-01-01");}
        return supplier;
    }
    private static long historyOrder(Connection c,long shop,long supplier,String status)throws Exception {
        return id(c,"INSERT INTO orders(shop_id,supplier_id,allocation_id,status,created_at) SELECT ?,?,allocation_id,?,TIMESTAMP '2000-01-01' FROM allocations WHERE supplier_id=? RETURNING order_id",shop,supplier,status,supplier);
    }
    private static void review(Connection c,long order,long supplier,boolean quality,boolean quantity,boolean onTime,String date)throws Exception {
        id(c,"INSERT INTO supplier_reviews(order_id,supplier_id,quality_ok,quantity_ok,on_time_ok,created_at) VALUES (?,?,?,?,?,?::timestamp) RETURNING review_id",order,supplier,quality,quantity,onTime,date);
    }
    private static long id(Connection c,String sql,Object... args)throws Exception {
        try(var s=c.prepareStatement(sql)){for(int i=0;i<args.length;i++)s.setObject(i+1,args[i]);try(var r=s.executeQuery()){assertTrue(r.next());return r.getLong(1);}}
    }
    private static long number(Connection c,String sql)throws Exception {
        try(var s=c.createStatement();var r=s.executeQuery(sql)){assertTrue(r.next());return r.getLong(1);}
    }
}
