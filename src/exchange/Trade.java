package exchange;

/** An executed trade between a resting (maker) order and an incoming (taker) order. */
public record Trade(long seq, int symbol, long price, long qty, long makerId, long takerId, Order.Side takerSide) { }
