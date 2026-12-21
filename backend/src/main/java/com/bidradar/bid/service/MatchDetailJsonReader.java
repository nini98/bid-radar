package com.bidradar.bid.service;

import com.bidradar.bid.dto.response.EligibilityCheckResponse;
import com.bidradar.bid.dto.response.RuleScoreResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Objects;

/** 저장된 적합도 규칙별 결과(`matched_keywords`)와 참가 자격 판정(`eligibility_checks`)을 응답 항목으로 읽는다. {@link BidNoticeMapper}만 쓴다 */
@Slf4j
final class MatchDetailJsonReader {

    /** 두 결과 모두 문자열·숫자·참거짓만 담은 평평한 JSON이라 날짜 등 Spring 설정이 필요 없다 */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private MatchDetailJsonReader() {
    }

    static List<RuleScoreResponse> readRuleScores(String matchedKeywords) {
        return read(matchedKeywords, new TypeReference<>() {});
    }

    static List<EligibilityCheckResponse> readEligibilityChecks(String eligibilityChecks) {
        return read(eligibilityChecks, new TypeReference<>() {});
    }

    /** 계산 순서 그대로 돌려준다. 비어 있거나 읽을 수 없으면 빈 목록이라 상세 조회는 계속된다 */
    private static <T> List<T> read(String json, TypeReference<List<T>> type) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<T> items = OBJECT_MAPPER.readValue(json, type);
            return items == null ? List.of() : items.stream().filter(Objects::nonNull).toList();
        } catch (JsonProcessingException e) {
            log.warn("적합도 항목별 결과를 읽지 못함: {}", e.getOriginalMessage());
            return List.of();
        }
    }
}
