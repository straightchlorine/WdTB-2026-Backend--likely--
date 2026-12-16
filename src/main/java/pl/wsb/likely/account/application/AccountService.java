package pl.wsb.likely.account.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.account.api.UserView;
import pl.wsb.likely.account.domain.AccountRole;
import pl.wsb.likely.account.repository.UserAccountRepository;

import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class AccountService {

    private final UserAccountRepository accounts;

    public AccountService(UserAccountRepository accounts) {
        this.accounts = accounts;
    }

    /** All accounts, by display name then id. The email is not part of the view. */
    public List<UserView> list() {
        return accounts.findAllByOrderByDisplayNameAscIdAsc().stream()
                .map(a -> new UserView(a.getId(), a.getDisplayName(), a.getRole().name()))
                .toList();
    }

    /** The caller for an id from the request header; empty when no such account exists. */
    public Optional<CurrentUser> findCurrentUser(Long id) {
        return accounts.findById(id)
                .map(a -> new CurrentUser(a.getId(), a.getRole() == AccountRole.ADMIN));
    }
}
