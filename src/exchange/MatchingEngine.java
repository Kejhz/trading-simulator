package exchange;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;

/**
 * Multithreaded matching engine. Symbols are sharded across worker threads
 * (symbol % workers) and each worker exclusively owns the books for its symbols,
 * so no locks are needed around matching and per-symbol ordering is preserved.
 */
public class MatchingEngine {
    private static final Order POISON = new Order(-1, 0, Order.Side.BUY, Order.Type.LIMIT, 0, 1, -1);

    private final int workers;
    private final List<BlockingQueue<Order>> queues = new ArrayList<>();
    private final List<Thread> threads = new ArrayList<>();
    private final OrderBook[] books;
    private final LongAdder processed = new LongAdder();
    private final LongAdder trades = new LongAdder();
    private final CountDownLatch done;

    /** @param tradeSink called from worker threads for every trade; must be thread-safe (may be null). */
    public MatchingEngine(int symbols, int workers, Consumer<Trade> tradeSink) {
        this.workers = workers;
        this.books = new OrderBook[symbols];
        for (int i = 0; i < symbols; i++) books[i] = new OrderBook();
        this.done = new CountDownLatch(workers);
        for (int w = 0; w < workers; w++) {
            BlockingQueue<Order> q = new ArrayBlockingQueue<>(1 << 16);
            queues.add(q);
            Thread t = new Thread(() -> runWorker(q, tradeSink), "matcher-" + w);
            threads.add(t);
            t.start();
        }
    }

    private void runWorker(BlockingQueue<Order> q, Consumer<Trade> sink) {
        try {
            while (true) {
                Order o = q.take();
                if (o == POISON) break;
                List<Trade> ts = books[o.symbol].submit(o);
                processed.increment();
                if (!ts.isEmpty()) {
                    trades.add(ts.size());
                    if (sink != null) ts.forEach(sink);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            done.countDown();
        }
    }

    public void submit(Order o) throws InterruptedException {
        queues.get(o.symbol % workers).put(o);
    }

    /** Signals end of input, waits for all queued orders to be processed. */
    public void shutdownAndWait() throws InterruptedException {
        for (BlockingQueue<Order> q : queues) q.put(POISON);
        done.await();
    }

    public long processedOrders() {
        return processed.sum();
    }

    public long tradeCount() {
        return trades.sum();
    }

    public OrderBook book(int symbol) {
        return books[symbol];
    }
}
