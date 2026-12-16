package pl.wsb.likely.market.api;

public record StatusCountsView(long open, long closed, long resolved, long cancelled) {}
