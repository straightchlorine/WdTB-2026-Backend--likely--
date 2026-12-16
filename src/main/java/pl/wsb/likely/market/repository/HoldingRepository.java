package pl.wsb.likely.market.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pl.wsb.likely.market.entity.Holding;

import java.util.List;
import java.util.Optional;

public interface HoldingRepository extends JpaRepository<Holding, Long> {

    Optional<Holding> findByWallet_IdAndQuestion_Id(Long walletId, Long questionId);

    @Query("select h from Holding h join fetch h.question where h.wallet.id = :walletId")
    List<Holding> findByWalletIdWithQuestion(@Param("walletId") Long walletId);

    @Query("select h from Holding h join fetch h.wallet where h.question.id = :questionId")
    List<Holding> findByQuestionIdWithWallet(@Param("questionId") Long questionId);
}
