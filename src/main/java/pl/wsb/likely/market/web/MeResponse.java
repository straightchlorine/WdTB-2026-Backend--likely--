package pl.wsb.likely.market.web;

import pl.wsb.likely.market.api.MeView;

import java.math.BigDecimal;

public record MeResponse(Long id, String displayName, String role, BigDecimal balance) {

    static MeResponse from(MeView v) {
        return new MeResponse(v.id(), v.displayName(), v.role(), v.balance());
    }
}
