# Distributed Financial Trading Simulator

A limit order book and multithreaded matching engine in Java, with Python market analytics.

## Design
- **Order book** (`OrderBook`): price-time priority. Best price matches first; at equal prices the earliest order matches first. Supports limit and market orders, partial fills, sweeping several price levels, and cancels. Trades execute at the resting order's price.
- **Matching engine** (`MatchingEngine`): symbols are sharded across worker threads, and each worker exclusively owns its order books, so matching needs no locks and per-symbol ordering is preserved.
- **Analytics** (`analytics/analyze.py`): volume, VWAP, volatility, order-flow imbalance, trade-size distribution and price-jump detection over the trade log, using pandas.

## Run
```bash
javac -d out src/exchange/*.java
java -cp out exchange.OrderBookTest                           # 16 correctness tests
java -cp out exchange.Benchmark 2000000 8 2 trades.csv        # orders, symbols, workers, output
python analytics/analyze.py trades.csv --plot analytics/market.png
```

## Measured performance
One run on a 2-core cloud container: 2,000,000 random orders over 8 symbols with 2 worker threads
completed in 0.86 s, about **2.3 million orders per second** end to end (1.9 million resulting trades).
This is an in-process benchmark with pre-generated orders and no network or disk in the hot path.
Your numbers will vary with hardware.
