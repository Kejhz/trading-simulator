package exchange;

/** A limit or market order. Prices are integer ticks to avoid floating-point error. */
public final class Order {
    public enum Side { BUY, SELL }

    public enum Type { LIMIT, MARKET }

    public final long id;
    public final int symbol;
    public final Side side;
    public final Type type;
    public final long price; // ticks; ignored for MARKET
    public final long seq;   // global arrival sequence, used for time priority
    public long remaining;

    public Order(long id, int symbol, Side side, Type type, long price, long qty, long seq) {
        if (qty <= 0) throw new IllegalArgumentException("qty must be positive");
        this.id = id;
        this.symbol = symbol;
        this.side = side;
        this.type = type;
        this.price = price;
        this.remaining = qty;
        this.seq = seq;
    }
}
