package pl.wsb.likely.scoring.api;

import java.math.BigDecimal;

/** A player's YES probability for one question, scale 6. */
public record ForecastInput(Long accountId, BigDecimal forecast) {}
