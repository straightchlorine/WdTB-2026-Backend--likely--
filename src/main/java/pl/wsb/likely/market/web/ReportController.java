package pl.wsb.likely.market.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pl.wsb.likely.market.application.QuestionService;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final QuestionService questions;

    public ReportController(QuestionService questions) {
        this.questions = questions;
    }

    @GetMapping("/status-counts")
    public StatusCountsResponse statusCounts() {
        return StatusCountsResponse.from(questions.statusCounts());
    }
}
