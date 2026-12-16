package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import pl.wsb.likely.MarketInvariants;
import pl.wsb.likely.RepositoryHooks;
import pl.wsb.likely.SeedIds;
import pl.wsb.likely.ServiceTest;
import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.entity.Outcome;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Two buys at once, on a private in-memory database. The optimistic locks ({@code @Version} on
 * question and wallet) let one commit and make the other fail with a conflict instead of both
 * pricing from the same stale state.
 */
@ServiceTest
@Import(RepositoryHooks.class)
@TestPropertySource(
        properties =
                "spring.datasource.url=jdbc:h2:mem:concurrent-buy;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
class ConcurrentBuyTest {

    @Autowired private TradingService trading;
    @Autowired private JdbcTemplate jdbc;

    private Long legia;
    private Long euro;
    private CurrentUser ola;
    private CurrentUser jakub;
    private CurrentUser piotr;
    private ExecutorService pool;

    @BeforeEach
    void setUp() {
        legia = SeedIds.question(jdbc, "legia");
        euro = SeedIds.question(jdbc, "quarter-finals");
        ola = new CurrentUser(SeedIds.account(jdbc, "ola@"), false);
        jakub = new CurrentUser(SeedIds.account(jdbc, "jakub.kucharski@"), false);
        piotr = new CurrentUser(SeedIds.account(jdbc, "piotr.lis@"), false);
        pool = Executors.newFixedThreadPool(4);
    }

    @AfterEach
    void removeHook() {
        RepositoryHooks.clear();
    }

    private int tradeCount() {
        return jdbc.queryForObject("select count(*) from trade", Integer.class);
    }

    /** Both threads load question and wallet before either writes, so they must collide. */
    private void meetAfterWalletIsRead() {
        CyclicBarrier barrier = new CyclicBarrier(2);

        RepositoryHooks.afterCall(
                call -> {
                    if (call.getMethod().getName().equals("findWithAccountByAccountId")) {
                        try {
                            barrier.await(10, TimeUnit.SECONDS);
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    }
                });
    }

    /** Runs the calls at the same time and returns the failure of each, or null for a success. */
    private List<Throwable> runTogether(List<Callable<?>> calls) throws Exception {
        List<Future<?>> futures = new ArrayList<>();
        for (Callable<?> call : calls) {
            futures.add(pool.submit(call));
        }

        List<Throwable> failures = new ArrayList<>();
        for (Future<?> future : futures) {
            try {
                future.get(30, TimeUnit.SECONDS);
                failures.add(null);
            } catch (ExecutionException e) {
                failures.add(e.getCause());
            }
        }

        pool.shutdown();
        return failures;
    }

    @Test
    @DisplayName(
            "Two buys on one question that read the same state: one commits, one gets a conflict")
    void sameQuestionOneLoses() throws Exception {
        int tradesBefore = tradeCount();
        meetAfterWalletIsRead();

        List<Throwable> results =
                runTogether(
                        List.of(
                                () ->
                                        trading.buy(
                                                legia,
                                                ola,
                                                Outcome.YES,
                                                new BigDecimal("10"),
                                                null),
                                () ->
                                        trading.buy(
                                                legia,
                                                jakub,
                                                Outcome.NO,
                                                new BigDecimal("10"),
                                                null)));

        assertThat(results.stream().filter(r -> r == null)).as("results %s", results).hasSize(1);
        assertThat(results.stream().filter(r -> r != null).toList())
                .singleElement()
                .isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(tradeCount()).isEqualTo(tradesBefore + 1);
        MarketInvariants.assertHold(jdbc);
    }

    @Test
    @DisplayName("Two buys from one wallet in different questions cannot spend the same balance")
    void sameWalletOneLoses() throws Exception {
        int tradesBefore = tradeCount();
        meetAfterWalletIsRead();

        List<Throwable> results =
                runTogether(
                        List.of(
                                () ->
                                        trading.buy(
                                                legia,
                                                piotr,
                                                Outcome.YES,
                                                new BigDecimal("10"),
                                                null),
                                () ->
                                        trading.buy(
                                                euro,
                                                piotr,
                                                Outcome.YES,
                                                new BigDecimal("10"),
                                                null)));

        assertThat(results.stream().filter(r -> r == null)).as("results %s", results).hasSize(1);
        assertThat(results.stream().filter(r -> r != null).toList())
                .singleElement()
                .isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(tradeCount()).isEqualTo(tradesBefore + 1);
        MarketInvariants.assertHold(jdbc);
    }

    @Test
    @DisplayName("Two first buys by one player in one question: the unique holding decides")
    void sameWalletSameQuestionOneLoses() throws Exception {
        meetAfterWalletIsRead();

        List<Throwable> results =
                runTogether(
                        List.of(
                                () ->
                                        trading.buy(
                                                euro, ola, Outcome.YES, new BigDecimal("10"), null),
                                () ->
                                        trading.buy(
                                                euro,
                                                ola,
                                                Outcome.NO,
                                                new BigDecimal("10"),
                                                null)));

        assertThat(results.stream().filter(r -> r == null)).as("results %s", results).hasSize(1);
        assertThat(results.stream().filter(r -> r != null).toList())
                .singleElement()
                .satisfiesAnyOf(
                        e -> assertThat(e).isInstanceOf(OptimisticLockingFailureException.class),
                        e -> assertThat(e).isInstanceOf(DataIntegrityViolationException.class));
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from holding h join wallet w on w.id = h.wallet_id where h.question_id = ? and w.account_id = ?",
                                Integer.class,
                                euro,
                                ola.id()))
                .isEqualTo(1);
        MarketInvariants.assertHold(jdbc);
    }

    @Test
    @DisplayName("Many rounds of racing buys keep every sum exact; failures are only conflicts")
    void stress() throws Exception {
        List<CurrentUser> players = List.of(ola, jakub, piotr);
        List<Callable<Throwable>> workers = new ArrayList<>();
        for (CurrentUser player : players) {
            workers.add(
                    () -> {
                        Throwable last = null;
                        for (int i = 0; i < 15; i++) {
                            Outcome side = i % 2 == 0 ? Outcome.YES : Outcome.NO;
                            try {
                                trading.buy(legia, player, side, new BigDecimal("3.5"), null);
                            } catch (OptimisticLockingFailureException
                                    | DataIntegrityViolationException e) {
                                last = e;
                            }
                        }

                        return last;
                    });
        }

        List<Future<Throwable>> futures = pool.invokeAll(workers, 60, TimeUnit.SECONDS);
        for (Future<Throwable> future : futures) {
            future.get();
        }

        pool.shutdown();

        // Three players make 15 attempts each. An attempt commits one trade or fails on a conflict.
        int committed =
                jdbc.queryForObject(
                        "select count(*) from trade where question_id = ? and shares = 3.5",
                        Integer.class,
                        legia);
        assertThat(committed).isBetween(1, 45);
        MarketInvariants.assertHold(jdbc);
    }
}
