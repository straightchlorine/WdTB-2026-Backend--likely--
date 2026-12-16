package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.QuestionDetailView;

import java.math.BigDecimal;
import java.time.Instant;

public record QuestionDetailResponse(
        Long id,
        String title,
        String description,
        String status,
        String outcome,
        String resolutionSource,
        Instant resolvedAt,
        Instant createdAt,
        Instant closeAt,
        Long creatorId,
        String creatorName,
        BigDecimal liquidityB,
        BigDecimal sharesYes,
        BigDecimal sharesNo,
        BigDecimal probabilityYes,
        BigDecimal volume,
        long tradeCount,
        boolean canResolve,
        PositionResponse myPosition) {

    static QuestionDetailResponse from(QuestionDetailView v) {
        return new QuestionDetailResponse(
                v.id(),
                v.title(),
                v.description(),
                v.status(),
                v.outcome(),
                v.resolutionSource(),
                v.resolvedAt(),
                v.createdAt(),
                v.closeAt(),
                v.creatorId(),
                v.creatorName(),
                v.liquidityB(),
                v.sharesYes(),
                v.sharesNo(),
                v.probabilityYes(),
                v.volume(),
                v.tradeCount(),
                v.canResolve(),
                PositionResponse.from(v.myPosition()));
    }
}
