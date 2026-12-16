package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.QuestionVolumeView;

import java.math.BigDecimal;

public record QuestionVolumeResponse(String title, long trades, BigDecimal volume) {

    static QuestionVolumeResponse from(QuestionVolumeView v) {
        return new QuestionVolumeResponse(v.title(), v.trades(), v.volume());
    }
}
