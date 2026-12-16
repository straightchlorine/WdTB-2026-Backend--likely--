package pl.wsb.likely.market.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.Check;

import pl.wsb.likely.account.domain.UserAccount;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A question about the future, with its own LMSR market.
 *
 * <p>Every trade changes the market state ({@link LmsrState}), so the question has
 * {@code @Version}. Two parallel buys must not price from the same stale state.
 *
 * <p>The caller sets the creation time (unlike in {@code UserAccount}), so tests and seed data can
 * choose it.
 */
@Entity
@Table(name = "question")
// b > 0, since the LMSR formula divides by b.
@Check(
        name = "ck_question",
        constraints =
                "liquidity_b > 0 and shares_yes >= 0 and shares_no >= 0 and close_at > created_at")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "creator_id")
    private UserAccount creator;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private QuestionStatus status;

    @Column(name = "close_at", nullable = false)
    private LocalDateTime closeAt;

    @Embedded private LmsrState market;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // Trade.question owns the relation (the foreign key is there), so changes here
    // would be ignored by the ORM.
    @OneToMany(mappedBy = "question")
    private List<Trade> trades = new ArrayList<>();

    protected Question() {}

    public Question(
            UserAccount creator,
            String title,
            String description,
            LocalDateTime closeAt,
            BigDecimal liquidityB,
            LocalDateTime createdAt) {
        if (liquidityB.signum() <= 0 || !closeAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("b must be positive and closeAt after createdAt");
        }

        this.creator = creator;
        this.title = title;
        this.description = description;
        this.status = QuestionStatus.OPEN;
        this.closeAt = closeAt;
        this.market = new LmsrState(liquidityB);
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public UserAccount getCreator() {
        return creator;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public QuestionStatus getStatus() {
        return status;
    }

    public LocalDateTime getCloseAt() {
        return closeAt;
    }

    public LmsrState getMarket() {
        return market;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** The status as the player sees it: an OPEN question whose close time has passed is CLOSED. */
    public QuestionStatus effectiveStatus(LocalDateTime now) {
        if (status == QuestionStatus.OPEN && !closeAt.isAfter(now)) {
            return QuestionStatus.CLOSED;
        }

        return status;
    }

    /** Moves the market by one buy. The caller has already checked the status. */
    public void buy(Outcome side, BigDecimal shares) {
        market.add(side, shares);
    }

    public void resolve() {
        finish(QuestionStatus.RESOLVED);
    }

    public void cancel() {
        finish(QuestionStatus.CANCELLED);
    }

    private void finish(QuestionStatus target) {
        if (status == QuestionStatus.RESOLVED || status == QuestionStatus.CANCELLED) {
            throw new IllegalStateException("question is already " + status);
        }

        status = target;
    }

    public long getVersion() {
        return version;
    }

    public List<Trade> getTrades() {
        return Collections.unmodifiableList(trades);
    }
}
