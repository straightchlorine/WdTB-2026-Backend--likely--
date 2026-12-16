package pl.wsb.likely.market.api;

import java.math.BigDecimal;
import java.time.Instant;

public record QuestionSummaryView(
        Long id,
        String title,
        String status,
        String outcome,
        Instant createdAt,
        Instant closeAt,
        BigDecimal probabilityYes,
        BigDecimal volume,
        long tradeCount) {}
