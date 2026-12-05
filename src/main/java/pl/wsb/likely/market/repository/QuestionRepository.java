package pl.wsb.likely.market.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import pl.wsb.likely.market.entity.Question;

public interface QuestionRepository extends JpaRepository<Question, Long> {}
