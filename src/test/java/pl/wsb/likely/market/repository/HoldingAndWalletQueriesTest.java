package pl.wsb.likely.market.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;

import pl.wsb.likely.SeedIds;
import pl.wsb.likely.account.repository.UserAccountRepository;
import pl.wsb.likely.market.entity.Holding;
import pl.wsb.likely.market.entity.Resolution;
import pl.wsb.likely.market.entity.Wallet;

import java.util.List;

@DataJpaTest
class HoldingAndWalletQueriesTest {

    @Autowired private HoldingRepository holdings;
    @Autowired private WalletRepository wallets;
    @Autowired private ResolutionRepository resolutions;
    @Autowired private UserAccountRepository accounts;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("One holding per wallet and question, or none")
    void holdingOfWalletInQuestion() {
        Long piotr = SeedIds.wallet(jdbc, "piotr.lis@");
        Long legia = SeedIds.question(jdbc, "legia");

        Holding found = holdings.findByWallet_IdAndQuestion_Id(piotr, legia).orElseThrow();

        assertThat(found.getSharesYes()).isEqualByComparingTo("10");
        assertThat(found.getSharesNo()).isEqualByComparingTo("0");
        assertThat(found.getPayout()).isNull();
        assertThat(holdings.findByWallet_IdAndQuestion_Id(piotr, SeedIds.question(jdbc, "nobel")))
                .isEmpty();
    }

    @Test
    @DisplayName("All holdings of a wallet, with the question loaded")
    void holdingsOfWallet() {
        List<Holding> found =
                holdings.findByWalletIdWithQuestion(SeedIds.wallet(jdbc, "piotr.lis@"));

        assertThat(found).hasSize(3).allMatch(h -> Hibernate.isInitialized(h.getQuestion()));
        assertThat(holdings.findByWalletIdWithQuestion(SeedIds.wallet(jdbc, "kuba@"))).isEmpty();
    }

    @Test
    @DisplayName("All holdings of a question, with the wallet loaded")
    void holdingsOfQuestion() {
        List<Holding> found =
                holdings.findByQuestionIdWithWallet(SeedIds.question(jdbc, "czechia"));

        assertThat(found).hasSize(3).allMatch(h -> Hibernate.isInitialized(h.getWallet()));
        assertThat(holdings.findByQuestionIdWithWallet(SeedIds.question(jdbc, "gta vi"))).isEmpty();
    }

    @Test
    @DisplayName("A wallet is found by its account, with the account loaded")
    void walletByAccount() {
        Wallet ola =
                wallets.findWithAccountByAccountId(SeedIds.account(jdbc, "ola@")).orElseThrow();

        assertThat(ola.getBalance()).isEqualByComparingTo("1012.8157");
        assertThat(Hibernate.isInitialized(ola.getAccount())).isTrue();
        assertThat(wallets.findWithAccountByAccountId(-1L)).isEmpty();
    }

    @Test
    @DisplayName("Resolutions of several questions at once")
    void resolutionsByQuestionIds() {
        List<Resolution> found =
                resolutions.findByQuestion_IdIn(
                        List.of(
                                SeedIds.question(jdbc, "average temperature"),
                                SeedIds.question(jdbc, "legia"),
                                SeedIds.question(jdbc, "czechia")));

        assertThat(found)
                .extracting(r -> r.getOutcome().name())
                .containsExactlyInAnyOrder("YES", "NO");
    }

    @Test
    @DisplayName("Accounts by display name, then id")
    void accountsSortedByName() {
        List<String> names =
                accounts.findAllByOrderByDisplayNameAscIdAsc().stream()
                        .map(a -> a.getDisplayName())
                        .toList();

        assertThat(names).hasSize(7).isSorted();
        assertThat(names.get(0)).isEqualTo("Admin");
    }
}
