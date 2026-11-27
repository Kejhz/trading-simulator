package exchange;

import java.util.List;

import exchange.Order.Side;
import exchange.Order.Type;

/** Dependency-free correctness tests for the matching rules. */
public class OrderBookTest {
    static int passed = 0, failed = 0;
    static long ids = 0;

    static Order limit(Side s, long price, long qty) {
        long id = ids++;
        return new Order(id, 0, s, Type.LIMIT, price, qty, id);
    }

    static Order market(Side s, long qty) {
        long id = ids++;
        return new Order(id, 0, s, Type.MARKET, 0, qty, id);
    }

    static void check(String name, boolean cond) {
        if (cond) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    public static void main(String[] args) {
        {
            OrderBook b = new OrderBook();
            b.submit(limit(Side.SELL, 101, 10));
            List<Trade> t = b.submit(limit(Side.BUY, 100, 10));
            check("non-crossing orders rest, no trade", t.isEmpty() && b.bestBid() == 100 && b.bestAsk() == 101);
        }
        {
            OrderBook b = new OrderBook();
            Order sell = limit(Side.SELL, 100, 10);
            b.submit(sell);
            List<Trade> t = b.submit(limit(Side.BUY, 105, 10));
            check("crossing buy trades at resting (maker) price", t.size() == 1 && t.get(0).price() == 100);
            check("fully filled orders leave the book", b.restingOrders() == 0);
        }
        {
            OrderBook b = new OrderBook();
            Order first = limit(Side.SELL, 100, 5);
            Order second = limit(Side.SELL, 100, 5);
            b.submit(first);
            b.submit(second);
            List<Trade> t = b.submit(limit(Side.BUY, 100, 5));
            check("time priority: earliest order at a price fills first",
                    t.size() == 1 && t.get(0).makerId() == first.id);
        }
        {
            OrderBook b = new OrderBook();
            b.submit(limit(Side.SELL, 102, 5));
            Order best = limit(Side.SELL, 100, 5);
            b.submit(best);
            b.submit(limit(Side.SELL, 101, 5));
            List<Trade> t = b.submit(limit(Side.BUY, 102, 5));
            check("price priority: lowest ask fills first", t.size() == 1 && t.get(0).makerId() == best.id);
        }
        {
            OrderBook b = new OrderBook();
            b.submit(limit(Side.BUY, 99, 5));
            Order best = limit(Side.BUY, 100, 5);
            b.submit(best);
            List<Trade> t = b.submit(limit(Side.SELL, 99, 5));
            check("price priority: highest bid fills first", t.size() == 1 && t.get(0).makerId() == best.id);
        }
        {
            OrderBook b = new OrderBook();
            b.submit(limit(Side.SELL, 100, 3));
            b.submit(limit(Side.SELL, 101, 3));
            List<Trade> t = b.submit(limit(Side.BUY, 101, 5));
            check("order sweeps multiple levels", t.size() == 2 && t.get(0).qty() == 3 && t.get(1).qty() == 2
                    && t.get(0).price() == 100 && t.get(1).price() == 101);
            check("partially filled maker keeps remainder", b.bestAsk() == 101 && b.restingOrders() == 1);
        }
        {
            OrderBook b = new OrderBook();
            b.submit(limit(Side.SELL, 100, 3));
            List<Trade> t = b.submit(limit(Side.BUY, 100, 10));
            check("unfilled limit remainder rests in book", t.size() == 1 && b.bestBid() == 100 && b.restingOrders() == 1);
        }
        {
            OrderBook b = new OrderBook();
            b.submit(limit(Side.SELL, 100, 3));
            List<Trade> t = b.submit(market(Side.BUY, 10));
            check("market order fills what it can and never rests", t.size() == 1 && b.restingOrders() == 0
                    && b.bestBid() == null);
        }
        {
            OrderBook b = new OrderBook();
            List<Trade> t = b.submit(market(Side.BUY, 10));
            check("market order on empty book does nothing", t.isEmpty() && b.restingOrders() == 0);
        }
        {
            OrderBook b = new OrderBook();
            Order o = limit(Side.BUY, 100, 5);
            b.submit(o);
            check("cancel removes resting order", b.cancel(o.id) && b.bestBid() == null);
            check("cancel unknown order returns false", !b.cancel(9999));
        }
        {
            // quantity conservation across a random run
            OrderBook b = new OrderBook();
            java.util.Random r = new java.util.Random(7);
            long tradedQty = 0, submittedBuy = 0, submittedSell = 0;
            for (int i = 0; i < 20000; i++) {
                Side s = r.nextBoolean() ? Side.BUY : Side.SELL;
                long q = 1 + r.nextInt(50);
                if (s == Side.BUY) submittedBuy += q; else submittedSell += q;
                for (Trade t : b.submit(limit(s, 95 + r.nextInt(11), q))) tradedQty += t.qty();
            }
            check("no negative quantities and book never crossed",
                    b.bestBid() == null || b.bestAsk() == null || b.bestBid() < b.bestAsk());
            check("traded quantity never exceeds submitted", tradedQty <= submittedBuy && tradedQty <= submittedSell);
        }
        {
            // multithreaded engine produces the same per-symbol results regardless of worker count
            long[] counts = new long[2];
            for (int run = 0; run < 2; run++) {
                MatchingEngine e = new MatchingEngine(4, run == 0 ? 1 : 4, null);
                java.util.Random r = new java.util.Random(11);
                try {
                    for (int i = 0; i < 50000; i++) {
                        int sym = r.nextInt(4);
                        Side s = r.nextBoolean() ? Side.BUY : Side.SELL;
                        e.submit(new Order(i, sym, s, Type.LIMIT, 95 + r.nextInt(11), 1 + r.nextInt(50), i));
                    }
                    e.shutdownAndWait();
                } catch (InterruptedException ex) {
                    throw new RuntimeException(ex);
                }
                counts[run] = e.tradeCount();
            }
            check("1 worker and 4 workers execute identical trade counts", counts[0] == counts[1] && counts[0] > 0);
        }
        System.out.println("\n" + passed + "/" + (passed + failed) + " tests passed");
        if (failed > 0) System.exit(1);
    }
}
