package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.PricePointView;

import java.math.BigDecimal;
import java.time.Instant;

public record PricePointResponse(
        Instant at, BigDecimal probabilityYes, String side, BigDecimal shares) {

    static PricePointResponse from(PricePointView v) {
        return new PricePointResponse(v.at(), v.probabilityYes(), v.side(), v.shares());
    }
}
