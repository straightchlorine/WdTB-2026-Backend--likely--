package pl.wsb.likely.market.api;

import java.math.BigDecimal;

/** A player's holding in one question; {@code payout} is null until the question is settled. */
public record PositionView(
        Long questionId,
        String title,
        String status,
        BigDecimal sharesYes,
        BigDecimal sharesNo,
        BigDecimal costBasis,
        BigDecimal probabilityYes,
        BigDecimal value,
        BigDecimal payout) {}
