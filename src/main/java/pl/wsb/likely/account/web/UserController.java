package pl.wsb.likely.account.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pl.wsb.likely.account.application.AccountService;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final AccountService accounts;

    public UserController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    public List<UserResponse> list() {
        return accounts.list().stream().map(UserResponse::from).toList();
    }
}
