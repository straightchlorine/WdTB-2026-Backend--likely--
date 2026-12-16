package pl.wsb.likely.market.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.domain.UserAccount;
import pl.wsb.likely.market.api.ResolutionChoice;
import pl.wsb.likely.market.api.ResolutionView;
import pl.wsb.likely.market.entity.Question;
import pl.wsb.likely.market.repository.HoldingRepository;
import pl.wsb.likely.market.repository.QuestionRepository;
import pl.wsb.likely.market.repository.ResolutionRepository;
import pl.wsb.likely.market.repository.TradeRepository;
import pl.wsb.likely.scoring.application.ScoringService;
import pl.wsb.likely.shared.DomainException;
import pl.wsb.likely.shared.ErrorCode;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/**
 * Permission checks and error mapping with mocks. The money paths are tested on a real database.
 */
class ResolutionServiceWiringTest {

    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 1, 1, 12, 0);
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);

    private final QuestionRepository questions = mock(QuestionRepository.class);
    private final HoldingRepository holdings = mock(HoldingRepository.class);
    private final TradeRepository trades = mock(TradeRepository.class);
    private final ResolutionRepository resolutions = mock(ResolutionRepository.class);
    private final ScoringService scoring = mock(ScoringService.class);
    private final ResolutionService service =
            new ResolutionService(questions, holdings, trades, resolutions, scoring, CLOCK);

    private Question question;

    @BeforeEach
    void setUp() {
        UserAccount creator = mock(UserAccount.class);
        when(creator.getId()).thenReturn(1L);
        question =
                new Question(
                        creator,
                        "Title",
                        null,
                        CREATED.plusDays(10),
                        new BigDecimal("100.0000"),
                        CREATED);
        when(questions.findById(5L)).thenReturn(Optional.of(question));
    }

    @Test
    @DisplayName("A stranger is refused before anything is read or written")
    void strangerIsForbidden() {
        assertThatThrownBy(
                        () ->
                                service.resolve(
                                        5L, new CurrentUser(2L, false), ResolutionChoice.YES, null))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.FORBIDDEN));

        verifyNoInteractions(holdings, trades, resolutions, scoring);
    }

    @Test
    @DisplayName("An unknown question is NOT_FOUND")
    void unknownQuestion() {
        when(questions.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(
                        () ->
                                service.resolve(
                                        9L,
                                        new CurrentUser(1L, false),
                                        ResolutionChoice.CANCEL,
                                        null))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    @DisplayName("CANCEL by an admin who is not the creator scores nobody and stores no resolution")
    void cancelDoesNotScore() {
        when(holdings.findByQuestionIdWithWallet(5L)).thenReturn(List.of());
        when(trades.spentByWallet(5L)).thenReturn(List.of());

        ResolutionView view =
                service.resolve(5L, new CurrentUser(99L, true), ResolutionChoice.CANCEL, "ignored");

        assertThat(view.status()).isEqualTo("CANCELLED");
        assertThat(view.scoredParticipants()).isZero();
        verifyNoInteractions(scoring, resolutions);
    }

    @Test
    @DisplayName("A finished question is ALREADY_FINISHED for its creator")
    void alreadyFinished() {
        question.cancel();

        assertThatThrownBy(
                        () ->
                                service.resolve(
                                        5L,
                                        new CurrentUser(1L, false),
                                        ResolutionChoice.CANCEL,
                                        null))
                .isInstanceOfSatisfying(
                        DomainException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.ALREADY_FINISHED));
    }
}
