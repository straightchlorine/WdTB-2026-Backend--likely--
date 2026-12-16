package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.StatusCountsView;

public record StatusCountsResponse(long open, long closed, long resolved, long cancelled) {

    static StatusCountsResponse from(StatusCountsView v) {
        return new StatusCountsResponse(v.open(), v.closed(), v.resolved(), v.cancelled());
    }
}
