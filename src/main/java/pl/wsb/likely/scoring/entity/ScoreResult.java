package pl.wsb.likely.scoring.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.hibernate.annotations.Check;

import pl.wsb.likely.account.domain.UserAccount;
import pl.wsb.likely.market.entity.Question;

import java.math.BigDecimal;

/**
 * The Brier score of one player in one resolved question. A player has at most one score per
 * question.
 *
 * <p>There is no scoring time: a score is created when its question is resolved, so the time is
 * {@code resolution.resolved_at}.
 */
@Entity
@Table(
        name = "score_result",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_score_result_account_question",
                        columnNames = {"account_id", "question_id"}))
@Check(name = "ck_score_result", constraints = "forecast between 0 and 1 and brier between 0 and 1")
public class ScoreResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id")
    private UserAccount account;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id")
    private Question question;

    // YES probability assigned to the player: the price after their last trade (highest id),
    // clamped to 0.5 on the side of their net position.
    // Net YES gives max(0.5, price), otherwise min(0.5, price). So a player who bought NO does not
    // get a YES forecast just because the price was high.
    @Column(name = "forecast", nullable = false, precision = 9, scale = 6)
    private BigDecimal forecast;

    // (forecast - result)^2, where result is 1 for YES and 0 for NO. Lower is better.
    @Column(name = "brier", nullable = false, precision = 9, scale = 6)
    private BigDecimal brier;

    protected ScoreResult() {}

    public ScoreResult(
            UserAccount account, Question question, BigDecimal forecast, BigDecimal brier) {
        if (isOutsideUnit(forecast) || isOutsideUnit(brier)) {
            throw new IllegalArgumentException("forecast and brier must be between 0 and 1");
        }

        this.account = account;
        this.question = question;
        this.forecast = forecast;
        this.brier = brier;
    }

    private static boolean isOutsideUnit(BigDecimal value) {
        return value.signum() < 0 || value.compareTo(BigDecimal.ONE) > 0;
    }

    public Long getId() {
        return id;
    }

    public UserAccount getAccount() {
        return account;
    }

    public Question getQuestion() {
        return question;
    }

    public BigDecimal getForecast() {
        return forecast;
    }

    public BigDecimal getBrier() {
        return brier;
    }
}
