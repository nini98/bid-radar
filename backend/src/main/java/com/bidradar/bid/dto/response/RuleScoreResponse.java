package com.bidradar.bid.dto.response;

/**
 * 적합도 채점 항목 하나의 결과.
 *
 * @param ruleName 규칙 이름 (예: techTagMatch). 화면이 표시 이름으로 바꾼다
 * @param maxScore 만점. 0이면 정보를 받지 못해 채점에서 빠진 항목이다
 */
public record RuleScoreResponse(String ruleName, int score, int maxScore, String reason) {
}
