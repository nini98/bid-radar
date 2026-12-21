package com.bidradar.bid.dto.response;

import com.bidradar.match.domain.BidMatchResultStatus;
import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.match.domain.MatchGrade;

import java.math.BigDecimal;
import java.util.List;

/**
 * @param matchedKeywords 규칙별 결과 JSON 원문. 화면은 ruleScores를 쓴다 (기존 계약이라 유지)
 * @param ruleScores      채점 항목별 결과 (계산 순서). 계산 실패이거나 읽을 수 없으면 빈 목록
 * @param eligibility     참가 자격 최종 판정. 계산 실패이거나 아직 다시 계산되지 않은 결과면 null
 * @param eligibilityChecks 지역·면허별 판정과 이유. eligibility가 null이거나 읽을 수 없으면 빈 목록
 */
public record MatchResultResponse(
        BidMatchResultStatus status,
        BigDecimal totalScore,
        MatchGrade grade,
        String displayText,
        BigDecimal scoreTech,
        BigDecimal scoreBusiness,
        BigDecimal scoreBudget,
        BigDecimal scoreRegion,
        String matchedKeywords,
        String scoreReason,
        List<RuleScoreResponse> ruleScores,
        EligibilityStatus eligibility,
        List<EligibilityCheckResponse> eligibilityChecks
) {}
