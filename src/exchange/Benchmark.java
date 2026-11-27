package exchange;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

import exchange.Order.Side;
import exchange.Order.Type;

/**
 * Generates a random order flow per symbol (random-walk mid price) and measures
 * end-to-end throughput of the matching engine. Writes a sample of trades to CSV
 * for the Python analytics.
 *
 * Usage: java exchange.Benchmark [orders] [symbols] [workers] [trades.csv]
 */
public class Benchmark {
    public static void main(String[] args) throws Exception {
        int orders = args.length > 0 ? Integer.parseInt(args[0]) : 2_000_000;
        int symbols = args.length > 1 ? Integer.parseInt(args[1]) : 8;
        int workers = args.length > 2 ? Integer.parseInt(args[2]) : Runtime.getRuntime().availableProcessors();
        String csv = args.length > 3 ? args[3] : "trades.csv";
        final int maxLogged = 300_000;

        // Pre-generate orders so the measurement covers matching, not random generation.
        Random rnd = new Random(42);
        long[] mid = new long[symbols];
        java.util.Arrays.fill(mid, 10_000);
        Order[] flow = new Order[orders];
        for (int i = 0; i < orders; i++) {
            int sym = rnd.nextInt(symbols);
            mid[sym] = Math.max(100, mid[sym] + rnd.nextInt(3) - 1);
            Side side = rnd.nextBoolean() ? Side.BUY : Side.SELL;
            boolean market = rnd.nextInt(20) == 0;
            // limit prices cluster around mid so a healthy share of orders cross
            long price = mid[sym] + (long) (rnd.nextGaussian() * 6);
            flow[i] = new Order(i, sym, side, market ? Type.MARKET : Type.LIMIT, price, 1 + rnd.nextInt(100), i);
        }

        ConcurrentLinkedQueue<Trade> log = new ConcurrentLinkedQueue<>();
        AtomicLong logged = new AtomicLong();
        MatchingEngine engine = new MatchingEngine(symbols, workers, t -> {
            if (logged.incrementAndGet() <= maxLogged) log.add(t);
        });

        // warm-up on a small slice is not reused; just run once and report honestly.
        long start = System.nanoTime();
        for (Order o : flow) engine.submit(o);
        engine.shutdownAndWait();
        double secs = (System.nanoTime() - start) / 1e9;

        System.out.printf("Orders processed : %,d%n", engine.processedOrders());
        System.out.printf("Trades executed  : %,d%n", engine.tradeCount());
        System.out.printf("Symbols / workers: %d / %d%n", symbols, workers);
        System.out.printf("Elapsed          : %.3f s%n", secs);
        System.out.printf("Throughput       : %,.0f orders/sec%n", engine.processedOrders() / secs);

        try (BufferedWriter w = Files.newBufferedWriter(Path.of(csv))) {
            w.write("seq,symbol,price,qty,maker_id,taker_id,taker_side\n");
            for (Trade t : log) {
                w.write(t.seq() + "," + t.symbol() + "," + t.price() + "," + t.qty() + ","
                        + t.makerId() + "," + t.takerId() + "," + t.takerSide() + "\n");
            }
        }
        System.out.println("Wrote " + Math.min(logged.get(), maxLogged) + " trades to " + csv);
    }
}
