package pl.wsb.likely.market.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.QuoteView;
import pl.wsb.likely.market.api.TradeResultView;
import pl.wsb.likely.market.entity.Holding;
import pl.wsb.likely.market.entity.Outcome;
import pl.wsb.likely.market.entity.Question;
import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.market.entity.Trade;
import pl.wsb.likely.market.entity.Wallet;
import pl.wsb.likely.market.repository.HoldingRepository;
import pl.wsb.likely.market.repository.QuestionRepository;
import pl.wsb.likely.market.repository.SpentBy;
import pl.wsb.likely.market.repository.TradeRepository;
import pl.wsb.likely.market.repository.WalletRepository;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

@Service
@Transactional(readOnly = true)
public class TradingService {

    private static final BigDecimal MIN_SHARES = new BigDecimal("0.01");
    private static final BigDecimal MAX_SHARES = new BigDecimal("1000");

    private static final List<Outcome> LADDER_SIDES =
            List.of(
                    Outcome.YES,
                    Outcome.YES,
                    Outcome.YES,
                    Outcome.YES,
                    Outcome.NO,
                    Outcome.NO,
                    Outcome.NO,
                    Outcome.NO);
    private static final List<BigDecimal> LADDER_SHARES =
            List.of("100", "50", "25", "10", "10", "25", "50", "100").stream()
                    .map(s -> new BigDecimal(s).setScale(4))
                    .toList();

    private final QuestionRepository questions;
    private final WalletRepository wallets;
    private final HoldingRepository holdings;
    private final TradeRepository trades;
    private final Clock clock;

    public TradingService(
            QuestionRepository questions,
            WalletRepository wallets,
            HoldingRepository holdings,
            TradeRepository trades,
            Clock clock) {
        this.questions = questions;
        this.wallets = wallets;
        this.holdings = holdings;
        this.trades = trades;
        this.clock = clock;
    }

    /** What a buy would cost now. With a caller it also says whether they can pay for it. */
    public QuoteView quote(
            Long questionId, Optional<CurrentUser> user, Outcome side, BigDecimal shares) {
        BigDecimal amount = checkShares(shares);
        Question question = openQuestion(questionId);
        BigDecimal balance = user.map(u -> walletOf(u).getBalance()).orElse(null);

        return quoteOf(question, side, amount, balance);
    }

    /** Quotes a ladder of buy sizes on both sides, all from the same market state. */
    public List<QuoteView> ladder(Long questionId, Optional<CurrentUser> user) {
        Question question = openQuestion(questionId);
        BigDecimal balance = user.map(u -> walletOf(u).getBalance()).orElse(null);

        return IntStream.range(0, LADDER_SIDES.size())
                .mapToObj(
                        i -> quoteOf(question, LADDER_SIDES.get(i), LADDER_SHARES.get(i), balance))
                .toList();
    }

    /**
     * Buys shares at the current price. One transaction: the market, the wallet, the holding and
     * the trade change together or not at all. {@code maxCost} may be null.
     */
    @Transactional
    public TradeResultView buy(
            Long questionId,
            CurrentUser user,
            Outcome side,
            BigDecimal shares,
            BigDecimal maxCost) {
        BigDecimal amount = checkShares(shares);
        LocalDateTime now = LocalDateTime.now(clock);
        Question question = openQuestion(questionId);

        // The creator picks the outcome, so trading in their own question would be a sure win.
        if (question.getCreator().getId().equals(user.id())) {
            throw new DomainException(
                    ErrorCode.CREATOR_CANNOT_TRADE,
                    "You created this question, so you cannot trade in it.");
        }

        Wallet wallet = walletOf(user);

        Lmsr.Quote quote = Lmsr.quote(question.getMarket(), side, amount);
        BigDecimal cost = quote.cost();
        if (maxCost != null && cost.compareTo(maxCost) > 0) {
            throw new DomainException(
                    ErrorCode.PRICE_MOVED,
                    "Cost "
                            + cost.toPlainString()
                            + " is more than your limit "
                            + maxCost.toPlainString()
                            + ".");
        }

        if (cost.compareTo(wallet.getBalance()) > 0) {
            throw new DomainException(
                    ErrorCode.INSUFFICIENT_BALANCE,
                    "Cost "
                            + cost.toPlainString()
                            + " is more than the balance "
                            + wallet.getBalance().toPlainString()
                            + ".");
        }

        question.buy(side, amount);
        wallet.debit(cost);

        Holding holding =
                holdings.findByWallet_IdAndQuestion_Id(wallet.getId(), questionId)
                        .orElseGet(() -> holdings.save(new Holding(wallet, question)));
        holding.add(side, amount);

        Trade trade =
                trades.save(
                        new Trade(
                                question,
                                wallet,
                                side,
                                amount,
                                cost,
                                quote.probabilityAfter(),
                                now));

        BigDecimal spent =
                trades.spentByQuestion(wallet.getId()).stream()
                        .filter(s -> s.getRefId().equals(questionId))
                        .map(SpentBy::getAmount)
                        .findFirst()
                        .orElse(cost);

        return new TradeResultView(
                Views.trade(trade, clock),
                quote.probabilityBefore(),
                wallet.getBalance(),
                Views.position(holding, spent, now));
    }

    private QuoteView quoteOf(
            Question question, Outcome side, BigDecimal shares, BigDecimal balance) {
        Lmsr.Quote quote = Lmsr.quote(question.getMarket(), side, shares);

        return new QuoteView(
                side.name(),
                shares,
                quote.cost(),
                quote.probabilityBefore(),
                quote.probabilityAfter(),
                balance == null ? null : quote.cost().compareTo(balance) <= 0,
                balance == null ? null : balance.subtract(quote.cost()));
    }

    // The web layer validates too; this keeps the market safe for any other caller.
    private static BigDecimal checkShares(BigDecimal shares) {
        if (shares == null
                || shares.compareTo(MIN_SHARES) < 0
                || shares.compareTo(MAX_SHARES) > 0
                || shares.stripTrailingZeros().scale() > 2) {
            throw new DomainException(
                    ErrorCode.VALIDATION,
                    "Shares must be between 0.01 and 1000 with at most two decimals.");
        }

        return shares.setScale(4);
    }

    private Question openQuestion(Long questionId) {
        Question question =
                questions
                        .findById(questionId)
                        .orElseThrow(
                                () ->
                                        new DomainException(
                                                ErrorCode.NOT_FOUND,
                                                "Question " + questionId + " does not exist."));

        if (question.effectiveStatus(LocalDateTime.now(clock)) != QuestionStatus.OPEN) {
            throw new DomainException(
                    ErrorCode.QUESTION_NOT_OPEN, "The question is not open for trading.");
        }

        return question;
    }

    private Wallet walletOf(CurrentUser user) {
        return wallets.findWithAccountByAccountId(user.id())
                .orElseThrow(
                        () -> new DomainException(ErrorCode.UNAUTHENTICATED, "Unknown account."));
    }
}
