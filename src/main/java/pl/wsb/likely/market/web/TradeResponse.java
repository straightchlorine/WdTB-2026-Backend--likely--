package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.TradeView;

import java.math.BigDecimal;
import java.time.Instant;

public record TradeResponse(
        Long id,
        Long questionId,
        String questionTitle,
        String side,
        BigDecimal shares,
        BigDecimal amount,
        BigDecimal priceAfter,
        Instant createdAt) {

    static TradeResponse from(TradeView v) {
        return new TradeResponse(
                v.id(),
                v.questionId(),
                v.questionTitle(),
                v.side(),
                v.shares(),
                v.amount(),
                v.priceAfter(),
                v.createdAt());
    }
}
