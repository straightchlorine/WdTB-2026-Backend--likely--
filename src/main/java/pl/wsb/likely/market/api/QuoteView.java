package pl.wsb.likely.market.api;

import java.math.BigDecimal;

/** The price of a buy; the last two are null for an anonymous caller. */
public record QuoteView(
        String side,
        BigDecimal shares,
        BigDecimal cost,
        BigDecimal probabilityBefore,
        BigDecimal probabilityAfter,
        Boolean canAfford,
        BigDecimal balanceAfter) {}
