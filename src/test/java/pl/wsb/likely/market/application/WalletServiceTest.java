package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import pl.wsb.likely.MutableClock;
import pl.wsb.likely.SeedIds;
import pl.wsb.likely.ServiceTest;
import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.MeView;
import pl.wsb.likely.market.api.PositionView;
import pl.wsb.likely.market.api.TradeView;
import pl.wsb.likely.market.api.WalletView;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

@ServiceTest
@TestPropertySource(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:read-services;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            "spring.jpa.properties.hibernate.generate_statistics=true"
        })
class WalletServiceTest {

    @Autowired private WalletService wallets;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;

    private CurrentUser piotr;
    private CurrentUser jakub;
    private CurrentUser admin;

    @BeforeEach
    void setUp() {
        clock.reset();
        piotr = new CurrentUser(SeedIds.account(jdbc, "piotr.lis@"), false);
        jakub = new CurrentUser(SeedIds.account(jdbc, "jakub.kucharski@"), false);
        admin = new CurrentUser(SeedIds.account(jdbc, "admin@"), true);
    }

    @Test
    @DisplayName("me: name, role and balance")
    void me() {
        MeView me = wallets.me(piotr);

        assertThat(me.id()).isEqualTo(piotr.id());
        assertThat(me.displayName()).isEqualTo("Piotr");
        assertThat(me.role()).isEqualTo("USER");
        assertThat(me.balance()).isEqualByComparingTo("1011.5948");
        assertThat(wallets.me(admin).role()).isEqualTo("ADMIN");
        assertThat(wallets.me(admin).balance()).isEqualByComparingTo("1000");
    }

    @Test
    @DisplayName("An unknown account has no wallet")
    void unknownAccount() {
        assertThatThrownBy(() -> wallets.me(new CurrentUser(987654L, false)))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    @Test
    @DisplayName("wallet: unsettled positions first, then newer questions; only unsettled count")
    void walletPositions() {
        WalletView wallet = wallets.wallet(piotr);

        assertThat(wallet.balance()).isEqualByComparingTo("1011.5948");
        assertThat(wallet.positions())
                .extracting(PositionView::status)
                .containsExactly("OPEN", "RESOLVED", "RESOLVED");
        assertThat(wallet.positions().get(0).title()).contains("Legia");
        assertThat(wallet.positions().get(1).title()).contains("Czechia");
        assertThat(wallet.positions().get(2).title()).contains("temperature");

        PositionView legia = wallet.positions().get(0);
        assertThat(legia.costBasis()).isEqualByComparingTo("5.1250");
        assertThat(legia.probabilityYes()).isEqualByComparingTo("0.450166");
        assertThat(legia.value()).isEqualTo(new BigDecimal("4.5017"));
        assertThat(legia.payout()).isNull();

        // Payouts are already in the balance, so only the Legia position adds to the value.
        assertThat(wallet.positionsValue()).isEqualTo(new BigDecimal("4.5017"));
        assertThat(wallet.totalValue()).isEqualByComparingTo("1016.0965");
    }

    @Test
    @DisplayName("wallet: a NO position is valued at 1 - p and a cancelled one at its refund")
    void walletNoPositionAndRefund() {
        WalletView wallet = wallets.wallet(jakub);

        PositionView legia =
                wallet.positions().stream()
                        .filter(p -> p.title().contains("Legia"))
                        .findFirst()
                        .orElseThrow();
        PositionView netflix =
                wallet.positions().stream()
                        .filter(p -> p.title().contains("Netflix"))
                        .findFirst()
                        .orElseThrow();

        // 30 * (1 - 0.450166) = 16.49502
        assertThat(legia.value()).isEqualTo(new BigDecimal("16.4950"));
        assertThat(legia.costBasis()).isEqualByComparingTo("15.3743");
        assertThat(netflix.status()).isEqualTo("CANCELLED");
        assertThat(netflix.payout()).isEqualByComparingTo("5.1250");
        assertThat(netflix.value()).isEqualByComparingTo("5.1250");
        assertThat(wallet.positions().get(0).payout()).isNull();
        assertThat(wallet.positionsValue()).isEqualTo(new BigDecimal("16.4950"));
    }

    @Test
    @DisplayName("A wallet without positions is its balance")
    void emptyWallet() {
        WalletView wallet = wallets.wallet(admin);

        assertThat(wallet.positions()).isEmpty();
        assertThat(wallet.positionsValue()).isEqualTo(new BigDecimal("0.0000"));
        assertThat(wallet.totalValue()).isEqualByComparingTo("1000");
    }

    @Test
    @DisplayName("trades: newest first, paged, with the question title")
    void trades() {
        Page<TradeView> page = wallets.trades(piotr, PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(3);
        List<Long> ids = page.getContent().stream().map(TradeView::id).toList();
        assertThat(ids).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(page.getContent().get(0).questionTitle()).contains("Legia");
        assertThat(page.getContent().get(0).side()).isEqualTo("YES");
        assertThat(page.getContent().get(0).amount()).isEqualByComparingTo("5.1250");
        assertThat(page.getContent().get(0).priceAfter()).isEqualByComparingTo("0.524979");

        Page<TradeView> second = wallets.trades(piotr, PageRequest.of(1, 2));
        assertThat(second.getContent()).hasSize(1);
        assertThat(second.getContent().get(0).id()).isEqualTo(ids.get(2));
        assertThat(second.getTotalPages()).isEqualTo(2);

        assertThat(wallets.trades(admin, PageRequest.of(0, 20)).getContent()).isEmpty();
    }
}
