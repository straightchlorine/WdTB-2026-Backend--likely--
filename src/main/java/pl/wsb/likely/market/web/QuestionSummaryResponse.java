package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.QuestionSummaryView;

import java.math.BigDecimal;
import java.time.Instant;

public record QuestionSummaryResponse(
        Long id,
        String title,
        String status,
        String outcome,
        Instant createdAt,
        Instant closeAt,
        BigDecimal probabilityYes,
        BigDecimal volume,
        long tradeCount) {

    static QuestionSummaryResponse from(QuestionSummaryView v) {
        return new QuestionSummaryResponse(
                v.id(),
                v.title(),
                v.status(),
                v.outcome(),
                v.createdAt(),
                v.closeAt(),
                v.probabilityYes(),
                v.volume(),
                v.tradeCount());
    }
}
