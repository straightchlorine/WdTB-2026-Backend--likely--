package pl.wsb.likely.market.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pl.wsb.likely.market.entity.Question;
import pl.wsb.likely.market.entity.QuestionStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    // Optional filters are null when unused. The pattern is a lower-case LIKE pattern whose
    // wildcards the caller has escaped with a backslash.
    @Query(
            value =
                    """
                    select q from Question q left join fetch q.creator
                    where q.status in :statuses
                      and (:closeAfter is null or q.closeAt > :closeAfter)
                      and (:closeUpTo is null or q.closeAt <= :closeUpTo)
                      and (:creatorId is null or q.creator.id = :creatorId)
                      and (:pattern is null or lower(q.title) like :pattern escape '\\')
                    """,
            countQuery =
                    """
                    select count(q) from Question q
                    where q.status in :statuses
                      and (:closeAfter is null or q.closeAt > :closeAfter)
                      and (:closeUpTo is null or q.closeAt <= :closeUpTo)
                      and (:creatorId is null or q.creator.id = :creatorId)
                      and (:pattern is null or lower(q.title) like :pattern escape '\\')
                    """)
    Page<Question> search(
            @Param("statuses") Collection<QuestionStatus> statuses,
            @Param("closeAfter") LocalDateTime closeAfter,
            @Param("closeUpTo") LocalDateTime closeUpTo,
            @Param("creatorId") Long creatorId,
            @Param("pattern") String pattern,
            Pageable pageable);

    // Same filter as search, ordered by volume. Only ids come back: the paged rows are then
    // loaded with findWithCreatorByIdIn.
    @Query(
            value =
                    """
                    select q.id from Question q left join q.trades t
                    where q.status in :statuses
                      and (:closeAfter is null or q.closeAt > :closeAfter)
                      and (:closeUpTo is null or q.closeAt <= :closeUpTo)
                      and (:creatorId is null or q.creator.id = :creatorId)
                      and (:pattern is null or lower(q.title) like :pattern escape '\\')
                    group by q.id
                    order by coalesce(sum(t.amount), 0) desc, q.id desc
                    """,
            countQuery =
                    """
                    select count(q) from Question q
                    where q.status in :statuses
                      and (:closeAfter is null or q.closeAt > :closeAfter)
                      and (:closeUpTo is null or q.closeAt <= :closeUpTo)
                      and (:creatorId is null or q.creator.id = :creatorId)
                      and (:pattern is null or lower(q.title) like :pattern escape '\\')
                    """)
    Page<Long> searchIdsByVolume(
            @Param("statuses") Collection<QuestionStatus> statuses,
            @Param("closeAfter") LocalDateTime closeAfter,
            @Param("closeUpTo") LocalDateTime closeUpTo,
            @Param("creatorId") Long creatorId,
            @Param("pattern") String pattern,
            Pageable pageable);

    @Query("select q from Question q left join fetch q.creator where q.id in :ids")
    List<Question> findWithCreatorByIdIn(@Param("ids") Collection<Long> ids);

    @Query("select q from Question q left join fetch q.creator where q.id = :id")
    Optional<Question> findWithCreatorById(@Param("id") Long id);

    @Query("select q.status as status, count(q) as total from Question q group by q.status")
    List<StatusCount> countByStatus();

    // How many questions of this status are past their close time.
    long countByStatusAndCloseAtLessThanEqual(QuestionStatus status, LocalDateTime now);
}
