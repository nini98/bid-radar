package com.bidradar.bid.service;

import com.bidradar.bid.dto.response.RuleScoreResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Objects;

/** 저장된 적합도 규칙별 결과(`bid_match_results.matched_keywords`)를 응답 항목으로 읽는다. {@link BidNoticeMapper}만 쓴다 */
@Slf4j
final class MatchedKeywordsReader {

    /** 규칙 결과는 문자열·숫자만 담은 평평한 JSON이라 날짜 등 Spring 설정이 필요 없다 */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private MatchedKeywordsReader() {
    }

    /** 계산 순서 그대로 돌려준다. 비어 있거나 읽을 수 없으면 빈 목록이라 상세 조회는 계속된다 (화면은 사유 문장을 대신 보여준다) */
    static List<RuleScoreResponse> read(String matchedKeywords) {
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
