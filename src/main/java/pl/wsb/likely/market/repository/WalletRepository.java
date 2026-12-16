package pl.wsb.likely.market.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pl.wsb.likely.market.entity.Wallet;

import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    @Query("select w from Wallet w join fetch w.account where w.account.id = :accountId")
    Optional<Wallet> findWithAccountByAccountId(@Param("accountId") Long accountId);
}
