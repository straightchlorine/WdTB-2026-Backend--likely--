package pl.wsb.likely.market.repository;

import java.math.BigDecimal;

/** A sum of trade amounts for one key: a question or a wallet, depending on the query. */
public interface SpentBy {

    Long getRefId();

    BigDecimal getAmount();
}
