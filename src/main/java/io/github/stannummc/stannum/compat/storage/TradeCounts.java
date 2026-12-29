package io.github.stannummc.stannum.compat.storage;

/** Optional bridge. Never return a shortened TradeList to the public recipe APIs. */
public interface TradeCounts {
    int stannum$matchingTrades(Object focus);
}
