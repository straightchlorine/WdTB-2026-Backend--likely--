package pl.wsb.likely.market.api;

import java.math.BigDecimal;
import java.time.Instant;

public record QuestionDetailView(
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
        PositionView myPosition) {}
