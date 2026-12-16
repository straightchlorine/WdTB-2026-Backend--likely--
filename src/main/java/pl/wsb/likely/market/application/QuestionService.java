package pl.wsb.likely.market.application;

import jakarta.persistence.EntityManager;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.domain.UserAccount;
import pl.wsb.likely.market.api.PositionView;
import pl.wsb.likely.market.api.PricePointView;
import pl.wsb.likely.market.api.QuestionDetailView;
import pl.wsb.likely.market.api.QuestionSort;
import pl.wsb.likely.market.api.QuestionSummaryView;
import pl.wsb.likely.market.api.QuestionVolumeView;
import pl.wsb.likely.market.api.StatusCountsView;
import pl.wsb.likely.market.entity.Question;
import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.market.entity.Resolution;
import pl.wsb.likely.market.entity.Trade;
import pl.wsb.likely.market.repository.HoldingRepository;
import pl.wsb.likely.market.repository.QuestionRepository;
import pl.wsb.likely.market.repository.QuestionStats;
import pl.wsb.likely.market.repository.ResolutionRepository;
import pl.wsb.likely.market.repository.SpentBy;
import pl.wsb.likely.market.repository.StatusCount;
import pl.wsb.likely.market.repository.TradeRepository;
import pl.wsb.likely.market.repository.WalletRepository;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class QuestionService {

    private static final int HISTORY_LIMIT = 500;
    private static final BigDecimal DEFAULT_LIQUIDITY = new BigDecimal("100.0000");
    private static final Duration MAX_CLOSE_AHEAD = Duration.ofDays(730);
    private static final BigDecimal HALF = new BigDecimal("0.500000");

    private final QuestionRepository questions;
    private final TradeRepository trades;
    private final ResolutionRepository resolutions;
    private final WalletRepository wallets;
    private final HoldingRepository holdings;
    private final EntityManager entityManager;
    private final Clock clock;

    public QuestionService(
            QuestionRepository questions,
            TradeRepository trades,
            ResolutionRepository resolutions,
            WalletRepository wallets,
            HoldingRepository holdings,
            EntityManager entityManager,
            Clock clock) {
        this.questions = questions;
        this.trades = trades;
        this.resolutions = resolutions;
        this.wallets = wallets;
        this.holdings = holdings;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /**
     * One page of questions. {@code status} is the effective status and may be null, {@code text}
     * matches the title case-insensitively and may be null or blank. The number of queries does not
     * grow with the number of rows on the page.
     */
    public Page<QuestionSummaryView> search(
            QuestionStatus status,
            String text,
            Long creatorId,
            QuestionSort sort,
            Pageable paging) {
        LocalDateTime now = LocalDateTime.now(clock);
        Set<QuestionStatus> statuses = EnumSet.allOf(QuestionStatus.class);
        LocalDateTime closeAfter = null;
        LocalDateTime closeUpTo = null;

        if (status == QuestionStatus.OPEN) {
            statuses = EnumSet.of(QuestionStatus.OPEN);
            closeAfter = now;
        } else if (status == QuestionStatus.CLOSED) {
            statuses = EnumSet.of(QuestionStatus.OPEN, QuestionStatus.CLOSED);
            closeUpTo = now;
        } else if (status != null) {
            statuses = EnumSet.of(status);
        }

        String pattern = likePattern(text);
        QuestionSort order = sort == null ? QuestionSort.NEWEST : sort;
        List<Question> page;
        long total;

        if (order == QuestionSort.VOLUME) {
            Page<Long> ids =
                    questions.searchIdsByVolume(
                            statuses,
                            closeAfter,
                            closeUpTo,
                            creatorId,
                            pattern,
                            PageRequest.of(paging.getPageNumber(), paging.getPageSize()));
            Map<Long, Question> byId =
                    questions.findWithCreatorByIdIn(ids.getContent()).stream()
                            .collect(Collectors.toMap(Question::getId, Function.identity()));

            page = ids.getContent().stream().map(byId::get).toList();
            total = ids.getTotalElements();
        } else {
            Sort sorting =
                    order == QuestionSort.CLOSING
                            ? Sort.by(Sort.Order.asc("closeAt"), Sort.Order.desc("id"))
                            : Sort.by(Sort.Order.desc("id"));
            Page<Question> found =
                    questions.search(
                            statuses,
                            closeAfter,
                            closeUpTo,
                            creatorId,
                            pattern,
                            PageRequest.of(paging.getPageNumber(), paging.getPageSize(), sorting));

            page = found.getContent();
            total = found.getTotalElements();
        }

        List<Long> ids = page.stream().map(Question::getId).toList();
        Map<Long, QuestionStats> stats =
                trades.statsByQuestion(ids).stream()
                        .collect(Collectors.toMap(QuestionStats::getRefId, Function.identity()));
        Map<Long, Resolution> resolved = resolutionsOf(ids);

        List<QuestionSummaryView> views =
                page.stream().map(q -> summary(q, stats.get(q.getId()), resolved, now)).toList();

        return new PageImpl<>(
                views, PageRequest.of(paging.getPageNumber(), paging.getPageSize()), total);
    }

    /** One question. A caller who is identified also gets their position and the resolve flag. */
    public QuestionDetailView detail(Long id, Optional<CurrentUser> user) {
        Question question = questions.findWithCreatorById(id).orElseThrow(() -> notFound(id));
        QuestionStats stats = trades.statsByQuestion(List.of(id)).stream().findFirst().orElse(null);
        Resolution resolution = resolutionsOf(List.of(id)).get(id);

        LocalDateTime now = LocalDateTime.now(clock);
        QuestionStatus status = question.effectiveStatus(now);
        boolean unfinished = status == QuestionStatus.OPEN || status == QuestionStatus.CLOSED;
        boolean canResolve =
                unfinished
                        && user.map(u -> u.admin() || question.getCreator().getId().equals(u.id()))
                                .orElse(false);
        PositionView position = user.map(u -> positionOf(question, u, now)).orElse(null);

        return detailOf(question, stats, resolution, canResolve, position);
    }

    /**
     * Price after each trade, oldest first. A 50% point at the creation time comes first, unless
     * the history was cut to the newest {@code HISTORY_LIMIT} trades.
     */
    public List<PricePointView> history(Long id) {
        Question question = questions.findById(id).orElseThrow(() -> notFound(id));
        List<Trade> newest =
                new ArrayList<>(
                        trades.findNewestInQuestion(id, PageRequest.of(0, HISTORY_LIMIT + 1)));
        boolean truncated = newest.size() > HISTORY_LIMIT;

        if (truncated) {
            newest.remove(HISTORY_LIMIT);
        }
        Collections.reverse(newest);

        List<PricePointView> points = new ArrayList<>();
        if (!truncated) {
            points.add(
                    new PricePointView(
                            Views.instant(question.getCreatedAt(), clock), HALF, null, null));
        }
        for (Trade trade : newest) {
            points.add(
                    new PricePointView(
                            Views.instant(trade.getCreatedAt(), clock),
                            trade.getPriceAfter(),
                            trade.getSide().name(),
                            trade.getShares()));
        }

        return points;
    }

    @Transactional
    public QuestionDetailView create(
            CurrentUser user,
            String title,
            String description,
            Instant closeAt,
            BigDecimal liquidityB) {
        LocalDateTime now = LocalDateTime.now(clock);

        // The upper bound also keeps out dates a browser cannot show: a JavaScript Date ends in
        // the year 275760.
        if (closeAt.isAfter(clock.instant().plus(MAX_CLOSE_AHEAD))) {
            throw new DomainException(
                    ErrorCode.VALIDATION, "closeAt must be within two years from now.", "closeAt");
        }

        LocalDateTime close = Views.localTime(closeAt, clock);

        if (!close.isAfter(now)) {
            throw new DomainException(
                    ErrorCode.VALIDATION, "closeAt must be in the future.", "closeAt");
        }

        String cleanDescription = description == null || description.isBlank() ? null : description;
        BigDecimal b = liquidityB == null ? DEFAULT_LIQUIDITY : liquidityB.setScale(4);
        UserAccount creator = entityManager.getReference(UserAccount.class, user.id());

        Question question =
                questions.save(
                        new Question(creator, title.trim(), cleanDescription, close, b, now));

        return detailOf(question, null, null, true, null);
    }

    /** Question counts by effective status. */
    public StatusCountsView statusCounts() {
        Map<QuestionStatus, Long> stored =
                questions.countByStatus().stream()
                        .collect(Collectors.toMap(StatusCount::getStatus, StatusCount::getTotal));
        long pastClose =
                questions.countByStatusAndCloseAtLessThanEqual(
                        QuestionStatus.OPEN, LocalDateTime.now(clock));

        return new StatusCountsView(
                stored.getOrDefault(QuestionStatus.OPEN, 0L) - pastClose,
                stored.getOrDefault(QuestionStatus.CLOSED, 0L) + pastClose,
                stored.getOrDefault(QuestionStatus.RESOLVED, 0L),
                stored.getOrDefault(QuestionStatus.CANCELLED, 0L));
    }

    /** Questions by trading volume, largest first. Questions without trades are left out. */
    public List<QuestionVolumeView> volumeByQuestion() {
        return trades.volumeByQuestion().stream()
                .map(v -> new QuestionVolumeView(v.getTitle(), v.getTrades(), v.getVolume()))
                .toList();
    }

    private QuestionSummaryView summary(
            Question question,
            QuestionStats stats,
            Map<Long, Resolution> resolved,
            LocalDateTime now) {
        Resolution resolution = resolved.get(question.getId());

        return new QuestionSummaryView(
                question.getId(),
                question.getTitle(),
                question.effectiveStatus(now).name(),
                resolution == null ? null : resolution.getOutcome().name(),
                Views.instant(question.getCreatedAt(), clock),
                Views.instant(question.getCloseAt(), clock),
                Lmsr.probabilityYes(question.getMarket()),
                volume(stats),
                stats == null ? 0 : stats.getTrades());
    }

    private QuestionDetailView detailOf(
            Question question,
            QuestionStats stats,
            Resolution resolution,
            boolean canResolve,
            PositionView myPosition) {
        QuestionStatus status = question.effectiveStatus(LocalDateTime.now(clock));

        return new QuestionDetailView(
                question.getId(),
                question.getTitle(),
                question.getDescription(),
                status.name(),
                resolution == null ? null : resolution.getOutcome().name(),
                resolution == null ? null : resolution.getSource(),
                resolution == null ? null : Views.instant(resolution.getResolvedAt(), clock),
                Views.instant(question.getCreatedAt(), clock),
                Views.instant(question.getCloseAt(), clock),
                question.getCreator().getId(),
                question.getCreator().getDisplayName(),
                question.getMarket().getLiquidityB(),
                question.getMarket().getSharesYes(),
                question.getMarket().getSharesNo(),
                Lmsr.probabilityYes(question.getMarket()),
                volume(stats),
                stats == null ? 0 : stats.getTrades(),
                canResolve,
                myPosition);
    }

    private PositionView positionOf(Question question, CurrentUser user, LocalDateTime now) {
        return wallets.findWithAccountByAccountId(user.id())
                .flatMap(w -> holdings.findByWallet_IdAndQuestion_Id(w.getId(), question.getId()))
                .map(
                        h ->
                                Views.position(
                                        h,
                                        trades.spentByQuestion(h.getWallet().getId()).stream()
                                                .filter(s -> s.getRefId().equals(question.getId()))
                                                .map(SpentBy::getAmount)
                                                .findFirst()
                                                .orElse(null),
                                        now))
                .orElse(null);
    }

    private Map<Long, Resolution> resolutionsOf(List<Long> ids) {
        return resolutions.findByQuestion_IdIn(ids).stream()
                .collect(Collectors.toMap(r -> r.getQuestion().getId(), Function.identity()));
    }

    private static BigDecimal volume(QuestionStats stats) {
        return stats == null ? Views.ZERO_POINTS : stats.getAmount();
    }

    // Lower-cased, with the LIKE wildcards of the text escaped so they match themselves.
    private static String likePattern(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }

        String escaped =
                text.trim()
                        .toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");

        return "%" + escaped + "%";
    }

    private static DomainException notFound(Long id) {
        return new DomainException(ErrorCode.NOT_FOUND, "Question " + id + " does not exist.");
    }
}
