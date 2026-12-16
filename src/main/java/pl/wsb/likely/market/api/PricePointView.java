package pl.wsb.likely.market.api;

import java.math.BigDecimal;
import java.time.Instant;

/** One point of a price history; {@code side} and {@code shares} are null for the anchor. */
public record PricePointView(
        Instant at, BigDecimal probabilityYes, String side, BigDecimal shares) {}
