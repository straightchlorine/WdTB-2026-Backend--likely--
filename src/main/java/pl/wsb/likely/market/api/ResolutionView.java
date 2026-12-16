package pl.wsb.likely.market.api;

import java.math.BigDecimal;
import java.time.Instant;

/** Outcome, source and time are null for CANCEL, which stores no resolution. */
public record ResolutionView(
        Long questionId,
        String status,
        String outcome,
        String source,
        Instant resolvedAt,
        int holdersPaid,
        BigDecimal totalPaid,
        int scoredParticipants) {}
