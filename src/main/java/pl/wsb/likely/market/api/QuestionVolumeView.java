package pl.wsb.likely.market.api;

import java.math.BigDecimal;

/** One row of the volume report: a question with its number of trades and their total amount. */
public record QuestionVolumeView(String title, long trades, BigDecimal volume) {}
