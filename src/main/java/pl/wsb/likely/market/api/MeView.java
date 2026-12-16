package pl.wsb.likely.market.api;

import java.math.BigDecimal;

public record MeView(Long id, String displayName, String role, BigDecimal balance) {}
