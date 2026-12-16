package pl.wsb.likely.market.repository;

import java.math.BigDecimal;

/** Trade count and volume of one question. */
public interface QuestionStats {

    Long getRefId();

    long getTrades();

    BigDecimal getAmount();
}
