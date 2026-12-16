package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.ResolutionView;

import java.math.BigDecimal;
import java.time.Instant;

public record ResolutionResponse(
        Long questionId,
        String status,
        String outcome,
        String source,
        Instant resolvedAt,
        int holdersPaid,
        BigDecimal totalPaid,
        int scoredParticipants) {

    static ResolutionResponse from(ResolutionView v) {
        return new ResolutionResponse(
                v.questionId(),
                v.status(),
                v.outcome(),
                v.source(),
                v.resolvedAt(),
                v.holdersPaid(),
                v.totalPaid(),
                v.scoredParticipants());
    }
}
