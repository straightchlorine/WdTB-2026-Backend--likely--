package pl.wsb.likely.market.api;

import java.math.BigDecimal;

public record TradeResultView(
        TradeView trade,
        BigDecimal probabilityBefore,
        BigDecimal balanceAfter,
        PositionView position) {}
