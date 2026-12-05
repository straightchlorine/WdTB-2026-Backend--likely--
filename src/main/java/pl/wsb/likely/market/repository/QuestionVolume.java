package pl.wsb.likely.market.repository;

import java.math.BigDecimal;

/** One row of the volume summary; the getters match the aliases in the query. */
public interface QuestionVolume {

    String getTitle();

    long getTrades();

    BigDecimal getVolume();
}
