package pl.wsb.likely.market.api;

import java.math.BigDecimal;
import java.time.Instant;

public record TradeView(
        Long id,
        Long questionId,
        String questionTitle,
        String side,
        BigDecimal shares,
        BigDecimal amount,
        BigDecimal priceAfter,
        Instant createdAt) {}
