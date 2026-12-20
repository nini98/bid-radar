package com.bidradar.match.service.rule;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.match.service.CompanyProfileContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BidTypeRuleTest {

    private final BidTypeRule rule = new BidTypeRule();

    @Test
    @DisplayName("입찰 방식과 계약 방식이 모두 일치하면 만점을 받는다")
    void 둘다일치시_만점() {
        // given
        BidNotice bid = bidNotice("전자입찰", "일반경쟁");
        CompanyProfileContext profile = profile(List.of("전자입찰"), List.of("일반경쟁"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isEqualTo(10);
    }

    @Test
    @DisplayName("입찰 방식만 일치하면 절반 점수를 받는다")
    void 하나만일치시_절반점수() {
        // given
        BidNotice bid = bidNotice("전자입찰", "수의계약");
        CompanyProfileContext profile = profile(List.of("전자입찰"), List.of("일반경쟁"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isEqualTo(5);
    }

    @Test
    @DisplayName("입찰·계약 방식 선호가 모두 미설정이면 항목 전체가 채점에서 제외된다")
    void 선호미설정시_채점제외() {
        // given
        BidNotice bid = bidNotice("전자입찰", "일반경쟁");
        CompanyProfileContext profile = profile(List.of(), List.of());

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isZero();
        assertThat(result.maxScore()).isZero();
        assertThat(result.reason()).isEqualTo("입찰 방식 선호 미설정, 계약 방식 선호 미설정");
    }

    @Test
    @DisplayName("입찰 방식만 적었고 일치하면 그 5점만 채점된다")
    void 입찰방식만_설정_일치시_5점중5점() {
        // given
        BidNotice bid = bidNotice("전자입찰", "일반경쟁");
        CompanyProfileContext profile = profile(List.of("전자입찰"), List.of());

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isEqualTo(5);
        assertThat(result.maxScore()).isEqualTo(5);
        assertThat(result.reason()).isEqualTo("입찰 방식 선호 일치: 전자입찰, 계약 방식 선호 미설정");
    }

    @Test
    @DisplayName("입찰 방식만 적었고 불일치하면 5점 만점에 0점이다")
    void 입찰방식만_설정_불일치시_5점중0점() {
        // given
        BidNotice bid = bidNotice("전자입찰", "일반경쟁");
        CompanyProfileContext profile = profile(List.of("직찰"), List.of());

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isZero();
        assertThat(result.maxScore()).isEqualTo(5);
    }

    @Test
    @DisplayName("공고에 입찰·계약 방식 정보가 모두 없으면 항목 전체가 채점에서 제외된다")
    void 공고정보없으면_채점제외() {
        // given
        BidNotice bid = bidNotice(null, null);
        CompanyProfileContext profile = profile(List.of("전자입찰"), List.of("일반경쟁"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isZero();
        assertThat(result.maxScore()).isZero();
        assertThat(result.reason()).isEqualTo("공고 입찰 방식 정보 없음, 공고 계약 방식 정보 없음");
    }

    @Test
    @DisplayName("둘 다 불일치하면 0점을 받는다")
    void 둘다불일치시_0점() {
        // given
        BidNotice bid = bidNotice("직찰", "지명경쟁");
        CompanyProfileContext profile = profile(List.of("전자입찰"), List.of("일반경쟁"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isEqualTo(0);
    }

    private BidNotice bidNotice(String bidType, String contractType) {
        return BidNotice.create(new BidNoticeCreateCommand(
                "EXT-1", "G2B", "테스트 공고", null, null, null, bidType, contractType, null, null,
                null, null, null, null, null, null, 0, false));
    }

    private CompanyProfileContext profile(List<String> preferredBidTypes, List<String> preferredContractTypes) {
        return new CompanyProfileContext(Set.of(), Set.of(), List.of(), null, null, null,
                preferredBidTypes, preferredContractTypes, Set.of());
    }
}
