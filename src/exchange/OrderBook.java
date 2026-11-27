package exchange;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import exchange.Order.Side;
import exchange.Order.Type;

/**
 * Limit order book for one symbol with price-time priority.
 * Best price matches first; at equal prices the earliest arrival matches first.
 * Not thread-safe by design: each book is owned by exactly one thread.
 */
public class OrderBook {
    /** price -> orders at that price in arrival order (LinkedHashMap keeps insertion order, O(1) cancel). */
    private final TreeMap<Long, LinkedHashMap<Long, Order>> bids = new TreeMap<>(Comparator.reverseOrder());
    private final TreeMap<Long, LinkedHashMap<Long, Order>> asks = new TreeMap<>();
    private final Map<Long, Order> byId = new HashMap<>();
    private long tradeSeq = 0;

    /** Submits an order, returning the trades it generated. Unfilled limit remainder rests in the book. */
    public List<Trade> submit(Order o) {
        List<Trade> trades = new ArrayList<>(2);
        TreeMap<Long, LinkedHashMap<Long, Order>> opposite = o.side == Side.BUY ? asks : bids;

        while (o.remaining > 0 && !opposite.isEmpty()) {
            Map.Entry<Long, LinkedHashMap<Long, Order>> level = opposite.firstEntry();
            long levelPrice = level.getKey();
            if (o.type == Type.LIMIT && !crosses(o, levelPrice)) break;

            var it = level.getValue().values().iterator();
            while (o.remaining > 0 && it.hasNext()) {
                Order maker = it.next();
                long qty = Math.min(o.remaining, maker.remaining);
                o.remaining -= qty;
                maker.remaining -= qty;
                trades.add(new Trade(tradeSeq++, o.symbol, levelPrice, qty, maker.id, o.id, o.side));
                if (maker.remaining == 0) {
                    it.remove();
                    byId.remove(maker.id);
                }
            }
            if (level.getValue().isEmpty()) opposite.remove(levelPrice);
        }

        if (o.remaining > 0 && o.type == Type.LIMIT) rest(o);
        return trades;
    }

    /** Cancels a resting order. Returns true if it was found. */
    public boolean cancel(long orderId) {
        Order o = byId.remove(orderId);
        if (o == null) return false;
        TreeMap<Long, LinkedHashMap<Long, Order>> side = o.side == Side.BUY ? bids : asks;
        LinkedHashMap<Long, Order> level = side.get(o.price);
        level.remove(orderId);
        if (level.isEmpty()) side.remove(o.price);
        return true;
    }

    public Long bestBid() {
        return bids.isEmpty() ? null : bids.firstKey();
    }

    public Long bestAsk() {
        return asks.isEmpty() ? null : asks.firstKey();
    }

    public int restingOrders() {
        return byId.size();
    }

    private boolean crosses(Order o, long levelPrice) {
        return o.side == Side.BUY ? levelPrice <= o.price : levelPrice >= o.price;
    }

    private void rest(Order o) {
        TreeMap<Long, LinkedHashMap<Long, Order>> side = o.side == Side.BUY ? bids : asks;
        side.computeIfAbsent(o.price, p -> new LinkedHashMap<>()).put(o.id, o);
        byId.put(o.id, o);
    }
}
