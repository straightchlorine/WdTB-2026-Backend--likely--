package pl.wsb.likely.market.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.ResolutionChoice;
import pl.wsb.likely.market.api.ResolutionView;
import pl.wsb.likely.market.entity.Holding;
import pl.wsb.likely.market.entity.Outcome;
import pl.wsb.likely.market.entity.Question;
import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.market.entity.Resolution;
import pl.wsb.likely.market.entity.Trade;
import pl.wsb.likely.market.repository.HoldingRepository;
import pl.wsb.likely.market.repository.QuestionRepository;
import pl.wsb.likely.market.repository.ResolutionRepository;
import pl.wsb.likely.market.repository.SpentBy;
import pl.wsb.likely.market.repository.TradeRepository;
import pl.wsb.likely.scoring.api.ForecastInput;
import pl.wsb.likely.scoring.application.ScoringService;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ResolutionService {

    private static final BigDecimal HALF = new BigDecimal("0.500000");

    private final QuestionRepository questions;
    private final HoldingRepository holdings;
    private final TradeRepository trades;
    private final ResolutionRepository resolutions;
    private final ScoringService scoring;
    private final Clock clock;

    public ResolutionService(
            QuestionRepository questions,
            HoldingRepository holdings,
            TradeRepository trades,
            ResolutionRepository resolutions,
            ScoringService scoring,
            Clock clock) {
        this.questions = questions;
        this.holdings = holdings;
        this.trades = trades;
        this.resolutions = resolutions;
        this.scoring = scoring;
        this.clock = clock;
    }

    /**
     * Settles a question: YES or NO pays 1 point per winning share and scores every player with a
     * net position; CANCEL refunds what each player spent. Everything is one transaction.
     */
    @Transactional
    public ResolutionView resolve(
            Long questionId, CurrentUser user, ResolutionChoice choice, String source) {
        LocalDateTime now = LocalDateTime.now(clock);
        Question question =
                questions
                        .findById(questionId)
                        .orElseThrow(
                                () ->
                                        new DomainException(
                                                ErrorCode.NOT_FOUND,
                                                "Question " + questionId + " does not exist."));

        if (!user.admin() && !question.getCreator().getId().equals(user.id())) {
            throw new DomainException(
                    ErrorCode.FORBIDDEN, "Only the creator or an admin can resolve a question.");
        }
        if (question.getStatus() == QuestionStatus.RESOLVED
                || question.getStatus() == QuestionStatus.CANCELLED) {
            throw new DomainException(
                    ErrorCode.ALREADY_FINISHED, "The question is already settled.");
        }
        if (choice != ResolutionChoice.CANCEL && now.isBefore(question.getCloseAt())) {
            throw new DomainException(
                    ErrorCode.NOT_CLOSED, "The question can be resolved after it closes.");
        }

        List<Holding> all = holdings.findByQuestionIdWithWallet(questionId);

        if (choice == ResolutionChoice.CANCEL) {
            return cancel(question, all);
        }

        // An admin who traded here would pick the outcome of their own bet. A cancel only refunds.
        if (all.stream().anyMatch(h -> h.getWallet().getAccount().getId().equals(user.id()))) {
            throw new DomainException(
                    ErrorCode.FORBIDDEN,
                    "You hold shares in this question, so you cannot resolve it.");
        }

        return settle(question, choice.outcome(), source, all, now);
    }

    private ResolutionView settle(
            Question question,
            Outcome outcome,
            String source,
            List<Holding> all,
            LocalDateTime now) {
        String cleanSource = source == null || source.isBlank() ? null : source.trim();

        List<ForecastInput> forecasts = forecasts(question.getId(), all);
        BigDecimal totalPaid = Views.ZERO_POINTS;
        int paid = 0;

        for (Holding holding : all) {
            BigDecimal payout =
                    outcome == Outcome.YES ? holding.getSharesYes() : holding.getSharesNo();

            holding.settle(payout);

            if (payout.signum() > 0) {
                holding.getWallet().credit(payout);
                totalPaid = totalPaid.add(payout);
                paid++;
            }
        }

        resolutions.save(new Resolution(question, outcome, cleanSource, now));
        question.resolve();

        int scored = scoring.scoreQuestion(question.getId(), outcome == Outcome.YES, forecasts);

        return new ResolutionView(
                question.getId(),
                QuestionStatus.RESOLVED.name(),
                outcome.name(),
                cleanSource,
                Views.instant(now, clock),
                paid,
                totalPaid,
                scored);
    }

    private ResolutionView cancel(Question question, List<Holding> all) {
        Map<Long, BigDecimal> spent =
                trades.spentByWallet(question.getId()).stream()
                        .collect(Collectors.toMap(SpentBy::getRefId, SpentBy::getAmount));
        BigDecimal totalPaid = Views.ZERO_POINTS;
        int paid = 0;

        for (Holding holding : all) {
            BigDecimal refund = spent.getOrDefault(holding.getWallet().getId(), Views.ZERO_POINTS);

            holding.settle(refund);

            if (refund.signum() > 0) {
                holding.getWallet().credit(refund);
                totalPaid = totalPaid.add(refund);
                paid++;
            }
        }

        question.cancel();

        return new ResolutionView(
                question.getId(),
                QuestionStatus.CANCELLED.name(),
                null,
                null,
                null,
                paid,
                totalPaid,
                0);
    }

    // A forecast is the YES price after the player's last trade. It stays on the player's side of
    // HALF: not below it for a net YES holder, not above it for a net NO holder.
    private List<ForecastInput> forecasts(Long questionId, List<Holding> all) {
        Map<Long, Holding> byWallet =
                all.stream()
                        .collect(Collectors.toMap(h -> h.getWallet().getId(), Function.identity()));
        List<ForecastInput> forecasts = new ArrayList<>();

        for (Trade last : trades.findLastTradesInQuestion(questionId)) {
            Holding holding = byWallet.get(last.getWallet().getId());

            if (holding == null || !holding.hasNetPosition()) {
                continue;
            }

            BigDecimal price = last.getPriceAfter();
            BigDecimal forecast = holding.isNetYes() ? price.max(HALF) : price.min(HALF);

            forecasts.add(new ForecastInput(holding.getWallet().getAccount().getId(), forecast));
        }

        return forecasts;
    }
}
