package pl.wsb.likely.account.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pl.wsb.likely.account.domain.UserAccount;
import pl.wsb.likely.market.entity.QuestionStatus;

import java.util.List;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    List<UserAccount> findAllByOrderByDisplayNameAscIdAsc();

    // Authors with at least one question in the given status, each listed once.
    @Query(
            """
            select distinct a
            from Question q join q.creator a
            where q.status = :status
            order by a.displayName
            """)
    List<UserAccount> authorsWithStatus(@Param("status") QuestionStatus status);
}
