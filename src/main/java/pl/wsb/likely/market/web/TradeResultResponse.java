package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.TradeResultView;

import java.math.BigDecimal;

public record TradeResultResponse(
        TradeResponse trade,
        BigDecimal probabilityBefore,
        BigDecimal balanceAfter,
        PositionResponse position) {

    static TradeResultResponse from(TradeResultView v) {
        return new TradeResultResponse(
                TradeResponse.from(v.trade()),
                v.probabilityBefore(),
                v.balanceAfter(),
                PositionResponse.from(v.position()));
    }
}
