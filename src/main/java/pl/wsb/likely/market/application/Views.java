package pl.wsb.likely.market.application;

import pl.wsb.likely.market.api.PositionView;
import pl.wsb.likely.market.api.TradeView;
import pl.wsb.likely.market.entity.Holding;
import pl.wsb.likely.market.entity.Question;
import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.market.entity.Trade;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;

/** Mapping shared by the market services. Entities never leave the transaction, Views do. */
final class Views {

    static final BigDecimal ZERO_POINTS = new BigDecimal("0.0000");

    private Views() {}

    static Instant instant(LocalDateTime time, Clock clock) {
        return time.atZone(clock.getZone()).toInstant();
    }

    static LocalDateTime localTime(Instant instant, Clock clock) {
        return LocalDateTime.ofInstant(instant, clock.getZone());
    }

    /**
     * The holding's question must be loaded. {@code costBasis} is null when the player spent
     * nothing.
     */
    static PositionView position(Holding holding, BigDecimal costBasis, LocalDateTime now) {
        Question question = holding.getQuestion();
        QuestionStatus status = question.effectiveStatus(now);
        BigDecimal probability = Lmsr.probabilityYes(question.getMarket());
        boolean settled = status == QuestionStatus.RESOLVED || status == QuestionStatus.CANCELLED;

        BigDecimal value;
        if (settled) {
            value = holding.getPayout() == null ? ZERO_POINTS : holding.getPayout();
        } else {
            value =
                    holding.getSharesYes()
                            .multiply(probability)
                            .add(
                                    holding.getSharesNo()
                                            .multiply(BigDecimal.ONE.subtract(probability)))
                            .setScale(4, RoundingMode.HALF_UP);
        }

        return new PositionView(
                question.getId(),
                question.getTitle(),
                status.name(),
                holding.getSharesYes(),
                holding.getSharesNo(),
                costBasis == null ? ZERO_POINTS : costBasis,
                probability,
                value,
                holding.getPayout());
    }

    /** The trade's question must be loaded. */
    static TradeView trade(Trade trade, Clock clock) {
        return new TradeView(
                trade.getId(),
                trade.getQuestion().getId(),
                trade.getQuestion().getTitle(),
                trade.getSide().name(),
                trade.getShares(),
                trade.getAmount(),
                trade.getPriceAfter(),
                instant(trade.getCreatedAt(), clock));
    }
}
