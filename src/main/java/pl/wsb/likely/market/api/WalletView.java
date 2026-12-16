package pl.wsb.likely.market.api;

import java.math.BigDecimal;
import java.util.List;

public record WalletView(
        BigDecimal balance,
        BigDecimal positionsValue,
        BigDecimal totalValue,
        List<PositionView> positions) {}
