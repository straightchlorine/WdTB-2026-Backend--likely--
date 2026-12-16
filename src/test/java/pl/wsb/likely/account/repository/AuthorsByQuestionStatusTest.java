package pl.wsb.likely.account.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;

import pl.wsb.likely.account.domain.UserAccount;
import pl.wsb.likely.market.entity.QuestionStatus;

import java.util.List;

@DataJpaTest
class AuthorsByQuestionStatusTest {

    @Autowired private UserAccountRepository accounts;

    @Test
    @Sql("/sql/questions-by-other-authors.sql")
    @DisplayName(
            "P2 Which authors have at least one question with a given status (e.g. RESOLVED)? Each"
                    + " author once.")
    void authorsOfResolvedQuestionsOnce() {
        List<UserAccount> found = accounts.authorsWithStatus(QuestionStatus.RESOLVED);

        // Firma has three RESOLVED questions in data.sql and is listed once;
        // Admin has one from the test data; Ola has only an OPEN one and is not listed.
        assertThat(found).extracting(UserAccount::getDisplayName).containsExactly("Admin", "Firma");
    }
}
