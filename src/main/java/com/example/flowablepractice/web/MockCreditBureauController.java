package com.example.flowablepractice.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.Map;

/**
 * Fake external credit bureau called by the BPMN HTTP task.
 */
@RestController
@RequestMapping("/api/mock/credit-bureau")
@Tag(name = "Mock credit bureau", description = "External system called by the HTTP task of the loan process")
public class MockCreditBureauController {

    @GetMapping
    @Operation(summary = "Names containing 'risky' score 520, 'average' score 660, anything else 760")
    public Map<String, Object> creditScore(@RequestParam String applicant) {
        String name = applicant.toLowerCase(Locale.ROOT);
        int score = name.contains("risky") ? 520 : name.contains("average") ? 660 : 760;
        return Map.of("applicant", applicant, "score", score, "bureau", "Mock Credit Bureau");
    }
}
