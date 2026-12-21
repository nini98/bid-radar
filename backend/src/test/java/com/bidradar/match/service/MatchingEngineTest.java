package com.bidradar.match.service;

import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.bidradar.match.service.eligibility.EligibilityRule;
import com.bidradar.match.service.eligibility.EligibilityCheck;
import com.bidradar.match.domain.EligibilityType;
import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.match.domain.MatchGrade;
import com.bidradar.match.service.rule.ScoreResult;
import com.bidradar.match.service.rule.ScoreRule;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class MatchingEngineTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    ScoreRule techTagMatch;
    @Mock
    ScoreRule businessAreaMatch;
    @Mock
    ScoreRule budgetRange;
    @Mock
    ScoreRule regionMatch;
    @Mock
    ScoreRule bidType;
    @Mock
    ScoreRule deadline;
    @Mock
    EligibilityRule regionEligibility;
    @Mock
    EligibilityRule licenseEligibility;
    @Mock
    ScoreRule extraRule;

    @Test
    @DisplayName("6개 룰의 점수를 합산해 총점을 계산한다")
    void 룰점수를_합산해서_총점계산() {
        // given
        stub(20, 20, 15, 10, 10, 10);
        MatchingEngine engine = engine();

        // when
        MatchCalculationResult result = engine.calculate(bid(), null, profile());

        // then
        assertThat(result.totalScore().intValue()).isEqualTo(100);
    }

    @Test
    @DisplayName("총점이 80점 이상이면 STRONG_REVIEW 등급을 받는다")
    void 총점80점이상_STRONG_REVIEW() {
        // given
        stub(20, 20, 15, 10, 3, 0); // 68/85 = 80점
        MatchingEngine engine = engine();

        // when
        MatchCalculationResult result = engine.calculate(bid(), null, profile());

        // then
        assertThat(result.grade()).isEqualTo(MatchGrade.STRONG_REVIEW);
    }

    @Test
    @DisplayName("총점이 60~79점이면 RECOMMENDED 등급을 받는다")
    void 총점60에서79점_RECOMMENDED() {
        // given
        stub(20, 20, 11, 0, 0, 0); // 51/85 = 60점
        MatchingEngine engine = engine();

        // when
        MatchCalculationResult result = engine.calculate(bid(), null, profile());

        // then
        assertThat(result.grade()).isEqualTo(MatchGrade.RECOMMENDED);
    }

    @Test
    @DisplayName("총점이 60점 미만이면 NEED_REVIEW 등급을 받는다")
    void 총점60점미만_NEED_REVIEW() {
        // given
        stub(20, 20, 10, 0, 0, 0); // 50/85 = 59점
        MatchingEngine engine = engine();

        // when
        MatchCalculationResult result = engine.calculate(bid(), null, profile());

        // then
        assertThat(result.grade()).isEqualTo(MatchGrade.NEED_REVIEW);
    }

    @Test
    @DisplayName("세부 컬럼에는 기술/사업분야/예산/지역 4개 룰의 점수만 매핑된다")
    void 세부컬럼에는_4개룰만_매핑() {
        // given
        stub(20, 18, 15, 10, 10, 10);
        MatchingEngine engine = engine();

        // when
        MatchCalculationResult result = engine.calculate(bid(), null, profile());

        // then
        assertThat(result.scoreTech().intValue()).isEqualTo(20);
        assertThat(result.scoreBusiness().intValue()).isEqualTo(18);
        assertThat(result.scoreBudget().intValue()).isEqualTo(15);
        assertThat(result.scoreRegion().intValue()).isEqualTo(10);
    }

    @Test
    @DisplayName("matched_keywords에 6개 룰 결과가 구조화된 JSON으로 저장된다")
    void matchedKeywords에_6개룰_구조화저장() throws Exception {
        // given
        stub(20, 20, 15, 10, 10, 10);
        MatchingEngine engine = engine();

        // when
        MatchCalculationResult result = engine.calculate(bid(), null, profile());

        // then
        JsonNode node = objectMapper.readTree(result.matchedKeywords());
        assertThat(node).hasSize(6);
        assertThat(node.get(0).get("ruleName").asText()).isEqualTo("techTagMatch");
        assertThat(node.get(0).get("score").asInt()).isEqualTo(20);
    }

    @Test
    @DisplayName("동일한 입력으로 반복 계산해도 항상 동일한 결과가 나온다")
    void 동일입력_반복계산시_결정론성() {
        // given
        stub(20, 20, 15, 10, 10, 10);
        MatchingEngine engine = engine();
        BidNotice bid = bid();
        CompanyProfileContext profile = profile();

        // when
        MatchCalculationResult first = engine.calculate(bid, null, profile);
        MatchCalculationResult second = engine.calculate(bid, null, profile);

        // then
        assertThat(first.totalScore()).isEqualByComparingTo(second.totalScore());
        assertThat(first.grade()).isEqualTo(second.grade());
        assertThat(first.matchedKeywords()).isEqualTo(second.matchedKeywords());
        assertThat(first.scoreReason()).isEqualTo(second.scoreReason());
    }

    @Test
    @DisplayName("등록된 룰이 늘어나 만점 합계가 달라져도 총점은 0~100 범위로 정규화된다")
    void 룰추가로_만점합계가_달라져도_정규화된다() {
        // given
        stub(20, 20, 15, 10, 10, 10);
        given(extraRule.calculate(any(), any(), any()))
                .willReturn(new ScoreResult("extraRule", 0, 20, "extra reason", List.of())); // 새 룰은 0/20
        MatchingEngine engine = new MatchingEngine(
                List.of(techTagMatch, businessAreaMatch, budgetRange, regionMatch, bidType, deadline, extraRule),
                List.of(),
                objectMapper
        );

        // when
        MatchCalculationResult result = engine.calculate(bid(), null, profile());

        // then
        assertThat(result.totalScore().intValue()).isBetween(0, 100);
        assertThat(result.totalScore().intValue()).isEqualTo(81); // 85/105 * 100 반올림
    }

    @Test
    @DisplayName("회사가 적은 조건 6개가 모두 채점 제외면 참가 자격 판정은 나와도 총점·등급이 없다")
    void 선호조건이_모두_채점제외면_점수없음() throws Exception {
        // given
        stubResults(
                ScoreResult.excluded("techTagMatch", "보유 기술 태그 미설정"),
                ScoreResult.excluded("businessAreaMatch", "보유 사업 분야 미설정"),
                ScoreResult.excluded("budgetRange", "선호 예산 범위 미설정"),
                ScoreResult.excluded("regionMatch", "선호 지역 미설정"),
                ScoreResult.excluded("bidType", "입찰 방식 선호 미설정, 계약 방식 선호 미설정"),
                ScoreResult.excluded("deadline", "마감 여유 선호 미설정"));

        // when
        MatchCalculationResult result = engine().calculate(bid(), null, profile());

        // then
        assertThat(result.totalScore()).isNull();
        assertThat(result.grade()).isNull();
        JsonNode node = objectMapper.readTree(result.matchedKeywords());
        assertThat(node).hasSize(6);
        assertThat(node.get(0).get("maxScore").asInt()).isZero();
        assertThat(result.eligibility()).isEqualTo(EligibilityStatus.ELIGIBLE);
    }

    @Test
    @DisplayName("기술 태그만 적었고 일치하면 채점 제외 항목은 빼고 100점이 된다")
    void 기술태그만_채점되고_일치하면_100점() {
        // given
        stubResults(
                new ScoreResult("techTagMatch", 20, 20, "보유 기술 태그 일치: Java", List.of("Java")),
                ScoreResult.excluded("businessAreaMatch", "보유 사업 분야 미설정"),
                ScoreResult.excluded("budgetRange", "선호 예산 범위 미설정"),
                ScoreResult.excluded("regionMatch", "선호 지역 미설정"),
                ScoreResult.excluded("bidType", "입찰 방식 선호 미설정, 계약 방식 선호 미설정"),
                ScoreResult.excluded("deadline", "마감 여유 선호 미설정"));

        // when
        MatchCalculationResult result = engine().calculate(bid(), null, profile());

        // then
        assertThat(result.totalScore().intValue()).isEqualTo(100);
        assertThat(result.grade()).isEqualTo(MatchGrade.STRONG_REVIEW);
    }

    @Test
    @DisplayName("기술 태그만 적었고 일치하지 않으면 점수 없음이 아니라 0점이다")
    void 기술태그만_채점되고_불일치면_0점() {
        // given
        stubResults(
                new ScoreResult("techTagMatch", 0, 20, "보유 기술 태그와 일치하는 내용 없음", List.of()),
                ScoreResult.excluded("businessAreaMatch", "보유 사업 분야 미설정"),
                ScoreResult.excluded("budgetRange", "선호 예산 범위 미설정"),
                ScoreResult.excluded("regionMatch", "선호 지역 미설정"),
                ScoreResult.excluded("bidType", "입찰 방식 선호 미설정, 계약 방식 선호 미설정"),
                ScoreResult.excluded("deadline", "마감 여유 선호 미설정"));

        // when
        MatchCalculationResult result = engine().calculate(bid(), null, profile());

        // then
        assertThat(result.totalScore().intValue()).isZero();
        assertThat(result.grade()).isEqualTo(MatchGrade.NEED_REVIEW);
    }

    @ParameterizedTest
    @CsvSource({
            "ELIGIBLE, ELIGIBLE, ELIGIBLE",
            "ELIGIBLE, NEEDS_CHECK, NEEDS_CHECK",
            "NEEDS_CHECK, ELIGIBLE, NEEDS_CHECK",
            "INELIGIBLE, NEEDS_CHECK, INELIGIBLE",
            "NEEDS_CHECK, INELIGIBLE, INELIGIBLE",
            "INELIGIBLE, ELIGIBLE, INELIGIBLE"
    })
    @DisplayName("최종 참가 자격은 지역과 면허 중 더 나쁜 판정이고, 점수와 등급은 자격과 관계없이 같다")
    void 최종_자격은_더_나쁜_판정이고_점수는_그대로다(EligibilityStatus region, EligibilityStatus license,
                                      EligibilityStatus expected) {
        // given
        stub(20, 20, 15, 10, 10, 10);

        // when
        MatchCalculationResult result = engine(region, license).calculate(bid(), null, profile());

        // then
        assertThat(result.eligibility()).isEqualTo(expected);
        assertThat(result.totalScore().intValue()).isEqualTo(100);
        assertThat(result.grade()).isEqualTo(MatchGrade.STRONG_REVIEW);
    }

    @Test
    @DisplayName("지역·면허별 판정과 이유가 지역, 면허 순서로 저장되고 점수 사유에는 섞이지 않는다")
    void 조건별_판정이_순서대로_저장된다() throws Exception {
        // given
        stub(20, 20, 15, 10, 10, 10);

        // when
        MatchCalculationResult result = engine(EligibilityStatus.INELIGIBLE, EligibilityStatus.NEEDS_CHECK)
                .calculate(bid(), null, profile());

        // then
        JsonNode checks = objectMapper.readTree(result.eligibilityChecks());
        assertThat(checks).hasSize(2);
        assertThat(checks.get(0).get("type").asText()).isEqualTo("REGION");
        assertThat(checks.get(0).get("status").asText()).isEqualTo("INELIGIBLE");
        assertThat(checks.get(1).get("type").asText()).isEqualTo("LICENSE");
        assertThat(checks.get(1).get("reason").asText()).isEqualTo("면허 이유");
        assertThat(result.scoreReason()).doesNotContain("지역 이유", "면허 이유");
    }

    private void stubResults(ScoreResult tech, ScoreResult business, ScoreResult budget, ScoreResult region,
                             ScoreResult type, ScoreResult deadlineResult) {
        given(techTagMatch.calculate(any(), any(), any())).willReturn(tech);
        given(businessAreaMatch.calculate(any(), any(), any())).willReturn(business);
        given(budgetRange.calculate(any(), any(), any())).willReturn(budget);
        given(regionMatch.calculate(any(), any(), any())).willReturn(region);
        given(bidType.calculate(any(), any(), any())).willReturn(type);
        given(deadline.calculate(any(), any(), any())).willReturn(deadlineResult);
    }

    private void stub(int tech, int business, int budget, int region,
                      int type, int deadlineScore) {
        given(techTagMatch.calculate(any(), any(), any()))
                .willReturn(new ScoreResult("techTagMatch", tech, 20, "tech reason", List.of()));
        given(businessAreaMatch.calculate(any(), any(), any()))
                .willReturn(new ScoreResult("businessAreaMatch", business, 20, "business reason", List.of()));
        given(budgetRange.calculate(any(), any(), any()))
                .willReturn(new ScoreResult("budgetRange", budget, 15, "budget reason", List.of()));
        given(regionMatch.calculate(any(), any(), any()))
                .willReturn(new ScoreResult("regionMatch", region, 10, "region reason", List.of()));
        given(bidType.calculate(any(), any(), any()))
                .willReturn(new ScoreResult("bidType", type, 10, "bidType reason", List.of()));
        given(deadline.calculate(any(), any(), any()))
                .willReturn(new ScoreResult("deadline", deadlineScore, 10, "deadline reason", List.of()));
    }

    private MatchingEngine engine() {
        return engine(EligibilityStatus.ELIGIBLE, EligibilityStatus.ELIGIBLE);
    }

    private MatchingEngine engine(EligibilityStatus region, EligibilityStatus license) {
        given(regionEligibility.evaluate(any(), any(), any()))
                .willReturn(new EligibilityCheck(EligibilityType.REGION, region, "지역 이유", false));
        given(licenseEligibility.evaluate(any(), any(), any()))
                .willReturn(new EligibilityCheck(EligibilityType.LICENSE, license, "면허 이유", false));
        return new MatchingEngine(
                List.of(techTagMatch, businessAreaMatch, budgetRange, regionMatch, bidType, deadline),
                List.of(licenseEligibility, regionEligibility),
                objectMapper
        );
    }

    private BidNotice bid() {
        return BidNotice.create(new BidNoticeCreateCommand(
                "EXT-1", "G2B", "테스트 공고", null, null, null, null, null, null, null,
                null, null, null, null, null, null, 0, false));
    }

    private CompanyProfileContext profile() {
        return new CompanyProfileContext(Set.of(), Set.of(), List.of(), null, null, null, List.of(), List.of(), Set.of());
    }
}
