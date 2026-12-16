package pl.wsb.likely.scoring.repository;

import java.math.BigDecimal;

/** One player in the ranking. The getter names match the aliases in the query. */
public interface RankingRow {

    Long getAccountId();

    String getDisplayName();

    BigDecimal getBrierSum();

    long getScored();

    BigDecimal getBalance();
}
