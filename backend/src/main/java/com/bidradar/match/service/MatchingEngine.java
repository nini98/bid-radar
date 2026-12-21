package com.bidradar.match.service;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.match.domain.MatchGrade;
import com.bidradar.match.service.eligibility.EligibilityCheck;
import com.bidradar.match.service.eligibility.EligibilityRule;
import com.bidradar.match.service.rule.ScoreResult;
import com.bidradar.match.service.rule.ScoreRule;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class MatchingEngine {

    private static final List<String> RULE_ORDER = List.of(
            "techTagMatch", "businessAreaMatch", "budgetRange", "regionMatch",
            "bidType", "deadline"
    );
    private static final int STRONG_REVIEW_THRESHOLD = 80;
    private static final int RECOMMENDED_THRESHOLD = 60;

    private final List<ScoreRule> scoreRules;
    private final List<EligibilityRule> eligibilityRules;
    private final ObjectMapper objectMapper;

    public MatchCalculationResult calculate(BidNotice bid, Company company, CompanyProfileContext profile) {
        List<ScoreResult> results = scoreRules.stream()
                .map(rule -> rule.calculate(bid, company, profile))
                .sorted(Comparator.comparingInt(result -> RULE_ORDER.indexOf(result.ruleName())))
                .toList();

        // 채점할 조건이 하나도 없으면 총점·등급 없이 "점수 없음"으로 둔다 (Issue #92 원칙 3)
        boolean scorable = results.stream().anyMatch(result -> !result.isExcluded());
        BigDecimal totalScore = scorable ? BigDecimal.valueOf(normalize(results)) : null;
        MatchGrade grade = scorable ? resolveGrade(totalScore.intValue()) : null;

        Map<String, ScoreResult> byRule = results.stream()
                .collect(Collectors.toMap(ScoreResult::ruleName, result -> result));

        String scoreReason = results.stream()
                .map(ScoreResult::reason)
                .collect(Collectors.joining(" / "));

        // 참가 자격은 점수와 서로 영향을 주지 않는다 (Issue #92 원칙 2)
        List<EligibilityCheck> checks = eligibilityRules.stream()
                .map(rule -> rule.evaluate(bid, company, profile))
                .sorted(Comparator.comparing(EligibilityCheck::type))
                .toList();
        EligibilityStatus eligibility = EligibilityStatus.worstOf(checks.stream().map(EligibilityCheck::status).toList());

        return new MatchCalculationResult(
                totalScore,
                grade,
                scoreOf(byRule, "techTagMatch"),
                scoreOf(byRule, "regionMatch"),
                scoreOf(byRule, "budgetRange"),
                scoreOf(byRule, "businessAreaMatch"),
                toJson(results),
                scoreReason,
                eligibility,
                toJson(checks)
        );
    }

    private int normalize(List<ScoreResult> results) {
        int rawScore = results.stream().mapToInt(ScoreResult::score).sum();
        int maxPossible = results.stream().mapToInt(ScoreResult::maxScore).sum();
        if (maxPossible == 0) {
            return 0;
        }
        return Math.round(rawScore * 100f / maxPossible);
    }

    private MatchGrade resolveGrade(int totalScore) {
        if (totalScore >= STRONG_REVIEW_THRESHOLD) {
            return MatchGrade.STRONG_REVIEW;
        }
        if (totalScore >= RECOMMENDED_THRESHOLD) {
            return MatchGrade.RECOMMENDED;
        }
        return MatchGrade.NEED_REVIEW;
    }

    private BigDecimal scoreOf(Map<String, ScoreResult> byRule, String ruleName) {
        return BigDecimal.valueOf(byRule.get(ruleName).score());
    }

    private String toJson(List<?> results) {
        try {
            return objectMapper.writeValueAsString(results);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
