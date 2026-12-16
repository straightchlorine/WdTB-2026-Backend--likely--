package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import pl.wsb.likely.MutableClock;
import pl.wsb.likely.SeedIds;
import pl.wsb.likely.ServiceTest;
import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.PricePointView;
import pl.wsb.likely.market.api.QuestionDetailView;
import pl.wsb.likely.market.api.QuestionSort;
import pl.wsb.likely.market.api.QuestionSummaryView;
import pl.wsb.likely.market.api.StatusCountsView;
import pl.wsb.likely.market.entity.QuestionStatus;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The read side on the untouched seed. Tests that write roll back. */
@ServiceTest
@TestPropertySource(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:read-services;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            "spring.jpa.properties.hibernate.generate_statistics=true"
        })
class QuestionServiceTest {

    private static final PageRequest FIRST = PageRequest.of(0, 20);

    @Autowired private QuestionService questions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private EntityManager entityManager;

    private Long firmaId;
    private CurrentUser firma;
    private CurrentUser admin;
    private CurrentUser piotr;
    private CurrentUser ola;

    @BeforeEach
    void setUp() {
        clock.reset();
        firmaId = SeedIds.account(jdbc, "firma@");
        firma = new CurrentUser(firmaId, false);
        admin = new CurrentUser(SeedIds.account(jdbc, "admin@"), true);
        piotr = new CurrentUser(SeedIds.account(jdbc, "piotr.lis@"), false);
        ola = new CurrentUser(SeedIds.account(jdbc, "ola@"), false);
    }

    private List<String> titles(Page<QuestionSummaryView> page) {
        return page.getContent().stream().map(QuestionSummaryView::title).toList();
    }

    private Page<QuestionSummaryView> search(
            QuestionStatus status, String text, QuestionSort sort) {
        return questions.search(status, text, null, sort, FIRST);
    }

    @Test
    @DisplayName("Without filters the list has every question, newest (highest id) first")
    void listNewestFirst() {
        Page<QuestionSummaryView> page = search(null, null, null);

        assertThat(page.getTotalElements()).isEqualTo(7);
        assertThat(page.getContent())
                .extracting(QuestionSummaryView::id)
                .isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    @DisplayName("A summary carries status, outcome, price, volume and trade count")
    void summaryContent() {
        QuestionSummaryView legia = byTitle(search(null, "legia", null), "legia");
        assertThat(legia.status()).isEqualTo("OPEN");
        assertThat(legia.outcome()).isNull();
        assertThat(legia.probabilityYes()).isEqualByComparingTo("0.450166");
        assertThat(legia.volume()).isEqualByComparingTo("20.4993");
        assertThat(legia.tradeCount()).isEqualTo(2);

        QuestionSummaryView temperature = byTitle(search(null, "temperature", null), "temperature");
        assertThat(temperature.status()).isEqualTo("RESOLVED");
        assertThat(temperature.outcome()).isEqualTo("YES");
        assertThat(temperature.tradeCount()).isEqualTo(3);

        QuestionSummaryView nobel = byTitle(search(null, "nobel", null), "nobel");
        assertThat(nobel.outcome()).isEqualTo("NO");
        assertThat(nobel.volume()).isEqualTo(new BigDecimal("0.0000"));
        assertThat(nobel.tradeCount()).isZero();
        assertThat(nobel.probabilityYes()).isEqualByComparingTo("0.5");

        QuestionSummaryView netflix = byTitle(search(null, "netflix", null), "netflix");
        assertThat(netflix.status()).isEqualTo("CANCELLED");
        assertThat(netflix.outcome()).isNull();

        assertThat(legia.createdAt()).isBefore(Instant.now());
        assertThat(legia.closeAt()).isAfter(Instant.now());
    }

    private static QuestionSummaryView byTitle(Page<QuestionSummaryView> page, String part) {
        return page.getContent().stream()
                .filter(q -> q.title().toLowerCase().contains(part))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("The status filter uses the effective status")
    void statusFilterIsEffective() {
        assertThat(search(QuestionStatus.OPEN, null, null).getTotalElements()).isEqualTo(2);
        assertThat(search(QuestionStatus.CLOSED, null, null).getTotalElements()).isEqualTo(1);
        assertThat(search(QuestionStatus.RESOLVED, null, null).getTotalElements()).isEqualTo(3);
        assertThat(search(QuestionStatus.CANCELLED, null, null).getTotalElements()).isEqualTo(1);

        // Six days later the Euro question (5 days) has passed its close time without any job.
        clock.advance(Duration.ofDays(6));

        Page<QuestionSummaryView> open = search(QuestionStatus.OPEN, null, null);
        Page<QuestionSummaryView> closed = search(QuestionStatus.CLOSED, null, null);
        assertThat(titles(open)).hasSize(1).first().asString().contains("Legia");
        assertThat(closed.getTotalElements()).isEqualTo(2);
        assertThat(closed.getContent())
                .extracting(QuestionSummaryView::status)
                .containsOnly("CLOSED");
    }

    @Test
    @DisplayName("Text search ignores case and treats % and _ as plain characters")
    void textSearch() {
        assertThat(titles(search(null, "POLAND", null))).hasSize(2);
        assertThat(titles(search(null, "  legia ", null))).hasSize(1);
        assertThat(search(null, "   ", null).getTotalElements()).isEqualTo(7);
        assertThat(search(null, "%", null).getTotalElements()).isZero();
        assertThat(search(null, "_", null).getTotalElements()).isZero();
        assertThat(search(null, "\\", null).getTotalElements()).isZero();
        assertThat(search(null, "nothing like this", null).getTotalElements()).isZero();
    }

    @Test
    @DisplayName("The creator filter keeps only that creator's questions")
    void creatorFilter() {
        assertThat(questions.search(null, null, firmaId, null, FIRST).getTotalElements())
                .isEqualTo(7);
        assertThat(questions.search(null, null, piotr.id(), null, FIRST).getTotalElements())
                .isZero();
    }

    @Test
    @DisplayName("closing soon: open questions by close time, then id desc")
    void closingSoon() {
        Page<QuestionSummaryView> page = search(QuestionStatus.OPEN, null, QuestionSort.CLOSING);

        assertThat(titles(page).get(0)).contains("Poland reach");
        assertThat(titles(page).get(1)).contains("Legia");
    }

    @Test
    @DisplayName("top volume: by traded points, questions without trades last by id desc")
    void topVolume() {
        Page<QuestionSummaryView> page = search(null, null, QuestionSort.VOLUME);

        assertThat(page.getTotalElements()).isEqualTo(7);
        assertThat(page.getContent())
                .extracting(q -> q.volume().toPlainString())
                .containsExactly(
                        "23.5613", "23.2793", "20.4993", "5.1250", "0.0000", "0.0000", "0.0000");

        List<Long> idsWithoutTrades =
                page.getContent().stream().skip(4).map(QuestionSummaryView::id).toList();
        assertThat(idsWithoutTrades).isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    @DisplayName("Pages are stable and report totals; rank order has no gaps or repeats")
    void paging() {
        for (QuestionSort sort : QuestionSort.values()) {
            List<Long> seen = new ArrayList<>();

            for (int p = 0; p < 3; p++) {
                Page<QuestionSummaryView> page =
                        questions.search(null, null, null, sort, PageRequest.of(p, 3));

                assertThat(page.getTotalElements()).isEqualTo(7);
                assertThat(page.getTotalPages()).isEqualTo(3);
                page.getContent().forEach(q -> seen.add(q.id()));
            }

            assertThat(seen).as(sort.name()).doesNotHaveDuplicates().hasSize(7);
        }

        assertThat(questions.search(null, null, null, null, PageRequest.of(5, 3)).getContent())
                .isEmpty();
    }

    @Test
    @DisplayName("A page costs at most 3 queries (4 for volume), not one per row")
    void noNPlusOne() {
        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        stats.clear();
        search(null, null, QuestionSort.NEWEST);
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(3);

        stats.clear();
        search(null, null, QuestionSort.VOLUME);
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(4);
    }

    @Test
    @DisplayName("Detail of an open question for an anonymous caller")
    void detailAnonymous() {
        Long legia = SeedIds.question(jdbc, "legia");

        QuestionDetailView detail = questions.detail(legia, Optional.empty());

        assertThat(detail.id()).isEqualTo(legia);
        assertThat(detail.status()).isEqualTo("OPEN");
        assertThat(detail.creatorId()).isEqualTo(firmaId);
        assertThat(detail.creatorName()).isEqualTo("Firma");

        assertThat(detail.liquidityB()).isEqualByComparingTo("100");
        assertThat(detail.sharesYes()).isEqualByComparingTo("10");
        assertThat(detail.sharesNo()).isEqualByComparingTo("30");
        assertThat(detail.probabilityYes()).isEqualByComparingTo("0.450166");
        assertThat(detail.volume()).isEqualByComparingTo("20.4993");
        assertThat(detail.tradeCount()).isEqualTo(2);

        assertThat(detail.canResolve()).isFalse();
        assertThat(detail.myPosition()).isNull();
        assertThat(detail.outcome()).isNull();
        assertThat(detail.resolutionSource()).isNull();
        assertThat(detail.resolvedAt()).isNull();
    }

    @Test
    @DisplayName("Detail shows the caller's position and whether they can resolve")
    void detailForCaller() {
        Long legia = SeedIds.question(jdbc, "legia");

        QuestionDetailView asPiotr = questions.detail(legia, Optional.of(piotr));
        assertThat(asPiotr.canResolve()).isFalse();
        assertThat(asPiotr.myPosition().sharesYes()).isEqualByComparingTo("10");
        assertThat(asPiotr.myPosition().sharesNo()).isEqualByComparingTo("0");
        assertThat(asPiotr.myPosition().costBasis()).isEqualByComparingTo("5.1250");
        // 10 * 0.450166 = 4.50166
        assertThat(asPiotr.myPosition().value()).isEqualTo(new BigDecimal("4.5017"));
        assertThat(asPiotr.myPosition().payout()).isNull();

        assertThat(questions.detail(legia, Optional.of(ola)).myPosition()).isNull();
        assertThat(questions.detail(legia, Optional.of(firma)).canResolve()).isTrue();
        assertThat(questions.detail(legia, Optional.of(admin)).canResolve()).isTrue();
    }

    @Test
    @DisplayName("A closed question can be resolved by its creator; a finished one by nobody")
    void canResolveByStatus() {
        Long gta = SeedIds.question(jdbc, "gta vi");
        Long temperature = SeedIds.question(jdbc, "temperature");
        Long netflix = SeedIds.question(jdbc, "netflix");

        assertThat(questions.detail(gta, Optional.of(firma)).canResolve()).isTrue();
        assertThat(questions.detail(gta, Optional.of(firma)).status()).isEqualTo("CLOSED");

        QuestionDetailView resolved = questions.detail(temperature, Optional.of(admin));
        assertThat(resolved.canResolve()).isFalse();
        assertThat(resolved.status()).isEqualTo("RESOLVED");
        assertThat(resolved.outcome()).isEqualTo("YES");
        assertThat(resolved.resolutionSource())
                .isEqualTo("IMGW monthly climate summary, August 2026");
        assertThat(resolved.resolvedAt()).isNotNull();

        QuestionDetailView cancelled = questions.detail(netflix, Optional.of(admin));
        assertThat(cancelled.canResolve()).isFalse();
        assertThat(cancelled.outcome()).isNull();
        assertThat(cancelled.resolvedAt()).isNull();
    }

    @Test
    @DisplayName("A resolved position shows the payout as its value and keeps the cost basis")
    void settledPosition() {
        Long czechia = SeedIds.question(jdbc, "czechia");

        QuestionDetailView detail = questions.detail(czechia, Optional.of(piotr));

        assertThat(detail.myPosition().status()).isEqualTo("RESOLVED");
        assertThat(detail.myPosition().payout()).isEqualByComparingTo("15");
        assertThat(detail.myPosition().value()).isEqualByComparingTo("15");
        assertThat(detail.myPosition().costBasis()).isEqualByComparingTo("7.7810");
    }

    @Test
    @DisplayName("History starts at the 50% anchor and lists trades oldest first")
    void history() {
        Long legia = SeedIds.question(jdbc, "legia");

        List<PricePointView> points = questions.history(legia);

        assertThat(points).hasSize(3);
        assertThat(points.get(0).probabilityYes()).isEqualTo(new BigDecimal("0.500000"));
        assertThat(points.get(0).side()).isNull();
        assertThat(points.get(0).shares()).isNull();

        assertThat(points.get(1).side()).isEqualTo("YES");
        assertThat(points.get(1).shares()).isEqualByComparingTo("10");
        assertThat(points.get(1).probabilityYes()).isEqualByComparingTo("0.524979");

        assertThat(points.get(2).side()).isEqualTo("NO");
        assertThat(points.get(2).probabilityYes()).isEqualByComparingTo("0.450166");
        assertThat(points).extracting(PricePointView::at).isSorted();
    }

    @Test
    @DisplayName("A question without trades has only the anchor")
    void historyWithoutTrades() {
        assertThat(questions.history(SeedIds.question(jdbc, "nobel"))).hasSize(1);
    }

    @Test
    @Transactional
    @DisplayName("History keeps the newest 500 trades and drops the anchor only when more exist")
    void historyLimit() {
        Long euro = SeedIds.question(jdbc, "quarter-finals");
        Long wallet = SeedIds.wallet(jdbc, "ola@");

        insertTrades(euro, wallet, 500);
        List<PricePointView> exactly = questions.history(euro);
        assertThat(exactly).hasSize(501);
        assertThat(exactly.get(0).side()).isNull();

        insertTrades(euro, wallet, 1);
        entityManager.clear();
        List<PricePointView> more = questions.history(euro);
        assertThat(more).hasSize(500);
        assertThat(more.get(0).side()).isEqualTo("YES");
        assertThat(more).extracting(PricePointView::at).isSorted();
    }

    private void insertTrades(Long questionId, Long walletId, int count) {
        jdbc.update(
                """
                insert into trade (question_id, wallet_id, side, shares, amount, price_after, created_at)
                select ?, ?, 'YES', 1.0000, 0.5000, 0.500000, current_timestamp
                from system_range(1, ?)
                """,
                questionId,
                walletId,
                count);
    }

    @Test
    @Transactional
    @DisplayName("Create trims the title, drops a blank description and defaults b to 100")
    void create() {
        Instant closeAt = clock.instant().plus(Duration.ofDays(10));

        QuestionDetailView created =
                questions.create(piotr, "  Will it rain?  ", "   ", closeAt, null);

        assertThat(created.id()).isNotNull();
        assertThat(created.title()).isEqualTo("Will it rain?");
        assertThat(created.description()).isNull();
        assertThat(created.status()).isEqualTo("OPEN");
        assertThat(created.creatorId()).isEqualTo(piotr.id());
        assertThat(created.creatorName()).isEqualTo("Piotr");
        assertThat(created.liquidityB()).isEqualTo(new BigDecimal("100.0000"));
        assertThat(created.sharesYes()).isEqualTo(new BigDecimal("0.0000"));
        assertThat(created.probabilityYes()).isEqualByComparingTo("0.500000");
        assertThat(created.volume()).isEqualTo(new BigDecimal("0.0000"));
        assertThat(created.tradeCount()).isZero();
        assertThat(created.canResolve()).isTrue();
        assertThat(created.myPosition()).isNull();
        assertThat(created.closeAt()).isEqualTo(closeAt);

        QuestionDetailView again = questions.detail(created.id(), Optional.of(piotr));
        assertThat(again.title()).isEqualTo("Will it rain?");
        assertThat(again.canResolve()).isTrue();

        QuestionDetailView custom =
                questions.create(ola, "Custom b", "Some text", closeAt, new BigDecimal("250.5"));
        assertThat(custom.liquidityB()).isEqualTo(new BigDecimal("250.5000"));
        assertThat(custom.description()).isEqualTo("Some text");
        assertThat(custom.canResolve()).isTrue();
    }

    @Test
    @DisplayName("Status counts on the seed, and after a close time passes")
    void statusCounts() {
        assertThat(questions.statusCounts()).isEqualTo(new StatusCountsView(2, 1, 3, 1));

        clock.advance(Duration.ofDays(6));

        assertThat(questions.statusCounts()).isEqualTo(new StatusCountsView(1, 2, 3, 1));
    }
}
