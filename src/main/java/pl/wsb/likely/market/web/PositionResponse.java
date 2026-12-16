package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.PositionView;

import java.math.BigDecimal;

public record PositionResponse(
        Long questionId,
        String title,
        String status,
        BigDecimal sharesYes,
        BigDecimal sharesNo,
        BigDecimal costBasis,
        BigDecimal probabilityYes,
        BigDecimal value,
        BigDecimal payout) {

    static PositionResponse from(PositionView v) {
        if (v == null) {
            return null;
        }

        return new PositionResponse(
                v.questionId(),
                v.title(),
                v.status(),
                v.sharesYes(),
                v.sharesNo(),
                v.costBasis(),
                v.probabilityYes(),
                v.value(),
                v.payout());
    }
}
