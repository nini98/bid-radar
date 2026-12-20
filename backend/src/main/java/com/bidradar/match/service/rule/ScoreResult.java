package com.bidradar.match.service.rule;

import java.util.List;

public record ScoreResult(
        String ruleName,
        int score,
        int maxScore,
        String reason,
        List<String> matched
) {

    /**
     * 회사가 그 조건을 적지 않았거나 공고에 그 정보가 없어 채점하지 않는 항목.
     * 점수와 만점 합계 양쪽에서 빠진다 (Issue #92 원칙 1).
     */
    public static ScoreResult excluded(String ruleName, String reason) {
        return new ScoreResult(ruleName, 0, 0, reason, List.of());
    }

    public boolean isExcluded() {
        return maxScore == 0;
    }
}
