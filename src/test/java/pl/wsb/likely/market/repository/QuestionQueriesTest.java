package pl.wsb.likely.market.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;

import pl.wsb.likely.SeedIds;
import pl.wsb.likely.market.entity.Question;
import pl.wsb.likely.market.entity.QuestionStatus;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The filters of GET /api/questions, against the seed (7 questions, all by Firma). */
@DataJpaTest
class QuestionQueriesTest {

    private static final Set<QuestionStatus> ALL = EnumSet.allOf(QuestionStatus.class);

    @Autowired private QuestionRepository questions;
    @Autowired private JdbcTemplate jdbc;

    private final LocalDateTime now = LocalDateTime.now();

    private Long id(String titlePart) {
        return SeedIds.question(jdbc, titlePart);
    }

    private List<Long> ids(Page<Question> page) {
        return page.getContent().stream().map(Question::getId).toList();
    }

    private Page<Question> search(
            Set<QuestionStatus> statuses,
            LocalDateTime closeAfter,
            LocalDateTime closeUpTo,
            Long creatorId,
            String pattern,
            Sort sort) {
        return questions.search(
                statuses, closeAfter, closeUpTo, creatorId, pattern, PageRequest.of(0, 20, sort));
    }

    @Test
    @DisplayName("No filter: every question, newest first, creator loaded")
    void noFilter() {
        Page<Question> page =
                search(ALL, null, null, null, null, Sort.by(Sort.Direction.DESC, "id"));

        assertThat(page.getTotalElements()).isEqualTo(7);
        assertThat(ids(page)).isSortedAccordingTo(java.util.Comparator.reverseOrder());
        assertThat(Hibernate.isInitialized(page.getContent().get(0).getCreator())).isTrue();
    }

    @Test
    @DisplayName("OPEN: stored OPEN and not yet past close time, soonest closing first")
    void openClosingSoon() {
        Page<Question> page =
                search(
                        Set.of(QuestionStatus.OPEN),
                        now,
                        null,
                        null,
                        null,
                        Sort.by("closeAt").ascending().and(Sort.by("id").descending()));

        assertThat(ids(page)).containsExactly(id("next euro"), id("legia"));
    }

    @Test
    @DisplayName("CLOSED: stored OPEN or CLOSED, and past close time")
    void closedIncludesOpenPastClose() {
        assertThat(
                        ids(
                                search(
                                        Set.of(QuestionStatus.OPEN, QuestionStatus.CLOSED),
                                        null,
                                        now,
                                        null,
                                        null,
                                        Sort.by("id"))))
                .containsExactly(id("gta vi"));

        // Ten days ahead, the 5-day Euro question counts as closed as well.
        assertThat(
                        ids(
                                search(
                                        Set.of(QuestionStatus.OPEN, QuestionStatus.CLOSED),
                                        null,
                                        now.plusDays(10),
                                        null,
                                        null,
                                        Sort.by("id"))))
                .containsExactly(id("next euro"), id("gta vi"));
    }

    @Test
    @DisplayName("RESOLVED and CANCELLED filter by stored status")
    void settledStatuses() {
        assertThat(
                        ids(
                                search(
                                        Set.of(QuestionStatus.RESOLVED),
                                        null,
                                        null,
                                        null,
                                        null,
                                        Sort.by("id"))))
                .containsExactly(id("average temperature"), id("czechia"), id("nobel"));

        assertThat(
                        ids(
                                search(
                                        Set.of(QuestionStatus.CANCELLED),
                                        null,
                                        null,
                                        null,
                                        null,
                                        Sort.by("id"))))
                .containsExactly(id("netflix"));
    }

    @Test
    @DisplayName("Title search is case-insensitive and treats % and _ literally")
    void titleSearch() {
        Sort byId = Sort.by("id");

        assertThat(ids(search(ALL, null, null, null, "%poland%", byId)))
                .containsExactly(id("next euro"), id("czechia"));
        assertThat(ids(search(ALL, null, null, null, "%legia warsaw%", byId)))
                .containsExactly(id("legia"));

        // Unescaped, "_" would match any character and so every title.
        assertThat(ids(search(ALL, null, null, null, "%\\_%", byId))).isEmpty();
        assertThat(ids(search(ALL, null, null, null, "%\\%%", byId))).isEmpty();
    }

    @Test
    @DisplayName("Creator filter")
    void creatorFilter() {
        Long firma = SeedIds.account(jdbc, "firma@");
        Long admin = SeedIds.account(jdbc, "admin@");

        assertThat(search(ALL, null, null, firma, null, Sort.by("id")).getTotalElements())
                .isEqualTo(7);
        assertThat(search(ALL, null, null, admin, null, Sort.by("id")).getTotalElements()).isZero();
    }

    @Test
    @DisplayName("Paging: total counts every match, the page holds the slice")
    void paging() {
        Page<Question> second =
                questions.search(ALL, null, null, null, null, PageRequest.of(1, 3, Sort.by("id")));

        assertThat(second.getTotalElements()).isEqualTo(7);
        assertThat(second.getTotalPages()).isEqualTo(3);
        assertThat(second.getContent()).hasSize(3);
    }

    @Test
    @DisplayName("Volume order: biggest sum of trade amounts first, ties by id desc")
    void volumeOrder() {
        Page<Long> page =
                questions.searchIdsByVolume(ALL, null, null, null, null, PageRequest.of(0, 20));

        // Volumes are 23.5613 for Czechia, 23.2793 for the temperature question, 20.4993 for
        // Legia and 5.1250 for Netflix. The other three questions have no trades.
        assertThat(page.getContent())
                .containsExactly(
                        id("czechia"),
                        id("average temperature"),
                        id("legia"),
                        id("netflix"),
                        id("nobel"),
                        id("gta vi"),
                        id("next euro"));
        assertThat(page.getTotalElements()).isEqualTo(7);
    }

    @Test
    @DisplayName("Volume order pages and filters like the plain search")
    void volumeOrderPagedAndFiltered() {
        Page<Long> third =
                questions.searchIdsByVolume(ALL, null, null, null, null, PageRequest.of(1, 3));
        Page<Long> open =
                questions.searchIdsByVolume(
                        Set.of(QuestionStatus.OPEN), now, null, null, null, PageRequest.of(0, 20));
        Page<Long> poland =
                questions.searchIdsByVolume(
                        ALL, null, null, null, "%poland%", PageRequest.of(0, 20));

        assertThat(third.getContent()).containsExactly(id("netflix"), id("nobel"), id("gta vi"));
        assertThat(third.getTotalElements()).isEqualTo(7);
        assertThat(open.getContent()).containsExactly(id("legia"), id("next euro"));
        assertThat(open.getTotalElements()).isEqualTo(2);
        assertThat(poland.getContent()).containsExactly(id("czechia"), id("next euro"));
        assertThat(poland.getTotalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("Questions by id come with their creator")
    void findWithCreator() {
        Long legia = id("legia");

        List<Question> many = questions.findWithCreatorByIdIn(List.of(legia, id("czechia")));
        Question one = questions.findWithCreatorById(legia).orElseThrow();

        assertThat(many).hasSize(2).allMatch(q -> Hibernate.isInitialized(q.getCreator()));
        assertThat(Hibernate.isInitialized(one.getCreator())).isTrue();
        assertThat(one.getCreator().getDisplayName()).isEqualTo("Firma");
        assertThat(questions.findWithCreatorById(-1L)).isEmpty();
    }

    @Test
    @DisplayName("Status counts: open 2, closed 1, resolved 3, cancelled 1")
    void statusCounts() {
        Map<QuestionStatus, Long> counts =
                questions.countByStatus().stream()
                        .collect(Collectors.toMap(StatusCount::getStatus, StatusCount::getTotal));

        assertThat(counts)
                .containsEntry(QuestionStatus.OPEN, 2L)
                .containsEntry(QuestionStatus.CLOSED, 1L)
                .containsEntry(QuestionStatus.RESOLVED, 3L)
                .containsEntry(QuestionStatus.CANCELLED, 1L);
    }

    @Test
    @DisplayName("Questions still stored OPEN that are past close time")
    void openPastClose() {
        assertThat(questions.countByStatusAndCloseAtLessThanEqual(QuestionStatus.OPEN, now))
                .isZero();
        assertThat(
                        questions.countByStatusAndCloseAtLessThanEqual(
                                QuestionStatus.OPEN, now.plusDays(10)))
                .isEqualTo(1);
        assertThat(
                        questions.countByStatusAndCloseAtLessThanEqual(
                                QuestionStatus.OPEN, now.plusDays(60)))
                .isEqualTo(2);
    }
}
