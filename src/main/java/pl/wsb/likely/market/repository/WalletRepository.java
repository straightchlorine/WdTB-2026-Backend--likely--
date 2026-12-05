package pl.wsb.likely.market.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import pl.wsb.likely.market.entity.Wallet;

public interface WalletRepository extends JpaRepository<Wallet, Long> {}
