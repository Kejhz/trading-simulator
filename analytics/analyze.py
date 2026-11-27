"""Market analytics over the trades produced by the Java matching engine.

Usage: python analytics/analyze.py trades.csv [--plot out.png]
"""

import argparse

import numpy as np
import pandas as pd


def load(path: str) -> pd.DataFrame:
    df = pd.read_csv(path)
    df["notional"] = df["price"] * df["qty"]
    return df


def per_symbol_summary(df: pd.DataFrame) -> pd.DataFrame:
    g = df.groupby("symbol")
    summary = pd.DataFrame(
        {
            "trades": g.size(),
            "volume": g["qty"].sum(),
            "vwap": g["notional"].sum() / g["qty"].sum(),
            "low": g["price"].min(),
            "high": g["price"].max(),
            "avg_trade_size": g["qty"].mean(),
        }
    )
    # volatility = standard deviation of log price changes between consecutive trades
    def vol(prices: pd.Series) -> float:
        r = np.log(prices).diff().dropna()
        return float(r.std())

    summary["tick_volatility"] = g["price"].apply(vol)
    return summary.round(4)


def order_flow_imbalance(df: pd.DataFrame) -> pd.DataFrame:
    """Share of traded volume initiated by buyers vs sellers, per symbol."""
    pivot = df.pivot_table(index="symbol", columns="taker_side", values="qty", aggfunc="sum").fillna(0)
    pivot["buy_share"] = pivot["BUY"] / (pivot["BUY"] + pivot["SELL"])
    return pivot.round(4)


def trade_size_distribution(df: pd.DataFrame) -> pd.Series:
    return df["qty"].describe(percentiles=[0.5, 0.9, 0.99]).round(2)


def detect_price_jumps(df: pd.DataFrame, z: float = 4.0) -> pd.DataFrame:
    """Trades whose price move vs the previous trade is z standard deviations from normal."""
    out = []
    for sym, g in df.sort_values("seq").groupby("symbol"):
        r = np.log(g["price"]).diff()
        sd = r.std()
        if sd and sd > 0:
            flagged = g[(r.abs() / sd) > z]
            out.append(flagged.assign(move=r[flagged.index]))
    return pd.concat(out) if out else pd.DataFrame()


def plot(df: pd.DataFrame, path: str) -> None:
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    fig, axes = plt.subplots(1, 2, figsize=(12, 4))
    for sym, g in df.groupby("symbol"):
        g = g.sort_values("seq")
        axes[0].plot(g["seq"].values, g["price"].rolling(500, min_periods=1).mean().values, label=f"sym {sym}", lw=1)
    axes[0].set_title("Trade price (rolling mean of 500 trades)")
    axes[0].set_xlabel("trade sequence")
    axes[0].set_ylabel("price (ticks)")
    axes[0].legend(fontsize=7, ncol=2)
    axes[1].hist(df["qty"], bins=40)
    axes[1].set_title("Trade size distribution")
    axes[1].set_xlabel("quantity")
    fig.tight_layout()
    fig.savefig(path, dpi=120)


def main() -> None:
    p = argparse.ArgumentParser()
    p.add_argument("csv")
    p.add_argument("--plot")
    args = p.parse_args()

    df = load(args.csv)
    print(f"{len(df):,} trades across {df['symbol'].nunique()} symbols\n")
    print("Per-symbol summary\n", per_symbol_summary(df), "\n")
    print("Order flow imbalance\n", order_flow_imbalance(df), "\n")
    print("Trade size distribution\n", trade_size_distribution(df), "\n")
    jumps = detect_price_jumps(df)
    print(f"Price jumps flagged (>4 sd): {len(jumps)}")
    if args.plot:
        plot(df, args.plot)
        print(f"Saved plot to {args.plot}")


if __name__ == "__main__":
    main()
