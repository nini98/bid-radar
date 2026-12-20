package com.bidradar.bid.dto.response;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;

/**
 * 적합도 채점 항목 하나의 결과.
 *
 * @param ruleName 규칙 이름 (예: techTagMatch). 화면이 표시 이름으로 바꾼다
 * @param maxScore 만점. 0이면 정보를 받지 못해 채점에서 빠진 항목이다
 */
public record RuleScoreResponse(String ruleName, int score, int maxScore, String reason) {

    private static final Logger log = LoggerFactory.getLogger(RuleScoreResponse.class);

    /** 규칙 결과는 문자열·숫자만 담은 평평한 JSON이라 날짜 등 Spring 설정이 필요 없다 */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * 저장된 규칙별 결과(`bid_match_results.matched_keywords`)를 계산 순서 그대로 바꾼다.
     * 비어 있거나 읽을 수 없으면 빈 목록을 돌려줘 상세 조회는 계속된다 (화면은 사유 문장을 대신 보여준다).
     */
    public static List<RuleScoreResponse> listFrom(String matchedKeywords) {
        if (matchedKeywords == null || matchedKeywords.isBlank()) return List.of();
        try {
            List<RuleScoreResponse> rules = OBJECT_MAPPER.readValue(matchedKeywords, new TypeReference<>() {});
            return rules == null ? List.of() : rules.stream().filter(Objects::nonNull).toList();
        } catch (JsonProcessingException e) {
            log.warn("적합도 항목별 결과를 읽지 못함: {}", e.getOriginalMessage());
            return List.of();
        }
    }
}
