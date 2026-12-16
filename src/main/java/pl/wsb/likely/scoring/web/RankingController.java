package pl.wsb.likely.scoring.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pl.wsb.likely.scoring.application.ScoringService;
import pl.wsb.likely.shared.PageResponse;

@RestController
@RequestMapping("/api/ranking")
public class RankingController {

    private final ScoringService scoring;

    public RankingController(ScoringService scoring) {
        this.scoring = scoring;
    }

    @GetMapping
    public PageResponse<RankingRowResponse> ranking(
            @RequestParam(defaultValue = "1") @Min(1) @Max(1000) int minScored,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(
                scoring.ranking(minScored, PageRequest.of(page, size)), RankingRowResponse::from);
    }
}
