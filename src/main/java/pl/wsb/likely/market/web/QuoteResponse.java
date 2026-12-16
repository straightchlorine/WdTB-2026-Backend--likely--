package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.QuoteView;

import java.math.BigDecimal;

public record QuoteResponse(
        String side,
        BigDecimal shares,
        BigDecimal cost,
        BigDecimal probabilityBefore,
        BigDecimal probabilityAfter,
        Boolean canAfford,
        BigDecimal balanceAfter) {

    static QuoteResponse from(QuoteView v) {
        return new QuoteResponse(
                v.side(),
                v.shares(),
                v.cost(),
                v.probabilityBefore(),
                v.probabilityAfter(),
                v.canAfford(),
                v.balanceAfter());
    }
}
