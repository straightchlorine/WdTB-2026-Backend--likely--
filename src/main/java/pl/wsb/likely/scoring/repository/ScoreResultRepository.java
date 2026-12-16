package pl.wsb.likely.scoring.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pl.wsb.likely.scoring.entity.ScoreResult;

public interface ScoreResultRepository extends JpaRepository<ScoreResult, Long> {

    // Lowest mean Brier first. The caller computes the mean from brierSum and scored.
    @Query(
            value =
                    """
                    select a.id as accountId, a.displayName as displayName,
                           sum(s.brier) as brierSum, count(s) as scored, w.balance as balance
                    from ScoreResult s join s.account a, Wallet w
                    where w.account = a
                    group by a.id, a.displayName, w.balance
                    having count(s) >= :minScored
                    order by avg(s.brier), count(s) desc, a.id
                    """,
            countQuery =
                    """
                    select count(a) from UserAccount a
                    where (select count(s) from ScoreResult s where s.account = a) >= :minScored
                    """)
    Page<RankingRow> ranking(@Param("minScored") long minScored, Pageable pageable);
}
