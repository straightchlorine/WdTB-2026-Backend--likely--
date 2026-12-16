package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.WalletView;

import java.math.BigDecimal;
import java.util.List;

public record WalletResponse(
        BigDecimal balance,
        BigDecimal positionsValue,
        BigDecimal totalValue,
        List<PositionResponse> positions) {

    static WalletResponse from(WalletView v) {
        return new WalletResponse(
                v.balance(),
                v.positionsValue(),
                v.totalValue(),
                v.positions().stream().map(PositionResponse::from).toList());
    }
}
