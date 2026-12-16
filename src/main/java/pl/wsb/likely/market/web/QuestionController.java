package pl.wsb.likely.market.web;

import io.swagger.v3.oas.annotations.Parameter;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pl.wsb.likely.account.api.CurrentUser;
import pl.wsb.likely.market.api.QuestionSort;
import pl.wsb.likely.market.application.QuestionService;
import pl.wsb.likely.market.entity.QuestionStatus;
import pl.wsb.likely.shared.PageResponse;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@RestController
@RequestMapping("/api/questions")
public class QuestionController {

    private final QuestionService questions;

    public QuestionController(QuestionService questions) {
        this.questions = questions;
    }

    @GetMapping
    public PageResponse<QuestionSummaryResponse> list(
            @RequestParam(required = false) @Pattern(regexp = "OPEN|CLOSED|RESOLVED|CANCELLED")
                    String status,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Long creatorId,
            @RequestParam(defaultValue = "newest") @Pattern(regexp = "newest|closing|volume")
                    String sort,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        QuestionStatus wanted = status == null ? null : QuestionStatus.valueOf(status);
        QuestionSort order = QuestionSort.valueOf(sort.toUpperCase(Locale.ROOT));

        return PageResponse.from(
                questions.search(wanted, q, creatorId, order, PageRequest.of(page, size)),
                QuestionSummaryResponse::from);
    }

    @GetMapping("/{id}")
    public QuestionDetailResponse detail(
            @PathVariable Long id, @Parameter(hidden = true) Optional<CurrentUser> user) {
        return QuestionDetailResponse.from(questions.detail(id, user));
    }

    @GetMapping("/{id}/history")
    public List<PricePointResponse> history(@PathVariable Long id) {
        return questions.history(id).stream().map(PricePointResponse::from).toList();
    }
}
