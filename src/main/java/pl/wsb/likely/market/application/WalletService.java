package pl.wsb.likely.market.application;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.MeView;
import pl.wsb.likely.market.api.PositionView;
import pl.wsb.likely.market.api.TradeView;
import pl.wsb.likely.market.api.WalletView;
import pl.wsb.likely.market.entity.Wallet;
import pl.wsb.likely.market.repository.HoldingRepository;
import pl.wsb.likely.market.repository.SpentBy;
import pl.wsb.likely.market.repository.TradeRepository;
import pl.wsb.likely.market.repository.WalletRepository;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class WalletService {

    private final WalletRepository wallets;
    private final HoldingRepository holdings;
    private final TradeRepository trades;
    private final Clock clock;

    public WalletService(
            WalletRepository wallets,
            HoldingRepository holdings,
            TradeRepository trades,
            Clock clock) {
        this.wallets = wallets;
        this.holdings = holdings;
        this.trades = trades;
        this.clock = clock;
    }

    public MeView me(CurrentUser user) {
        Wallet wallet = walletOf(user);

        return new MeView(
                wallet.getAccount().getId(),
                wallet.getAccount().getDisplayName(),
                wallet.getAccount().getRole().name(),
                wallet.getBalance());
    }

    /** Balance plus every position. Unsettled positions come first, then newer questions first. */
    public WalletView wallet(CurrentUser user) {
        Wallet wallet = walletOf(user);
        LocalDateTime now = LocalDateTime.now(clock);

        Map<Long, BigDecimal> spent =
                trades.spentByQuestion(wallet.getId()).stream()
                        .collect(Collectors.toMap(SpentBy::getRefId, SpentBy::getAmount));
        List<PositionView> positions =
                holdings.findByWalletIdWithQuestion(wallet.getId()).stream()
                        .map(h -> Views.position(h, spent.get(h.getQuestion().getId()), now))
                        .sorted(
                                Comparator.comparing((PositionView p) -> p.payout() != null)
                                        .thenComparing(
                                                PositionView::questionId,
                                                Comparator.reverseOrder()))
                        .toList();

        // Payouts are already in the balance, so only unsettled positions add to the value.
        BigDecimal positionsValue =
                positions.stream()
                        .filter(p -> p.payout() == null)
                        .map(PositionView::value)
                        .reduce(Views.ZERO_POINTS, BigDecimal::add);

        return new WalletView(
                wallet.getBalance(),
                positionsValue,
                wallet.getBalance().add(positionsValue),
                positions);
    }

    /** The caller's trades, newest first. */
    public Page<TradeView> trades(CurrentUser user, Pageable paging) {
        Pageable newestFirst =
                PageRequest.of(
                        paging.getPageNumber(),
                        paging.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "id"));

        return trades.findPageByAccountId(user.id(), newestFirst).map(t -> Views.trade(t, clock));
    }

    private Wallet walletOf(CurrentUser user) {
        return wallets.findWithAccountByAccountId(user.id())
                .orElseThrow(
                        () -> new DomainException(ErrorCode.UNAUTHENTICATED, "Unknown account."));
    }
}
