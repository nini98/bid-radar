package com.bidradar.match.service.rule;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.match.service.CompanyProfileContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RegionMatchRuleTest {

    private final RegionMatchRule rule = new RegionMatchRule();

    @Test
    @DisplayName("선호 지역이 미설정이면 채점에서 제외된다")
    void 선호지역_미설정시_채점제외() {
        // given
        BidNotice bid = bidNotice("서울특별시");
        CompanyProfileContext profile = profile(List.of());

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isZero();
        assertThat(result.maxScore()).isZero();
        assertThat(result.reason()).isEqualTo("선호 지역 미설정");
    }

    @Test
    @DisplayName("공고 지역 정보가 없으면 채점에서 제외된다")
    void 공고지역없으면_채점제외() {
        // given
        BidNotice bid = bidNotice(null);
        CompanyProfileContext profile = profile(List.of("서울특별시"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isZero();
        assertThat(result.maxScore()).isZero();
        assertThat(result.reason()).isEqualTo("공고 지역 정보 없음");
    }

    @Test
    @DisplayName("공고 지역이 선호 지역 목록에 포함되면 만점을 받는다")
    void 선호지역포함시_만점() {
        // given
        BidNotice bid = bidNotice("서울특별시");
        CompanyProfileContext profile = profile(List.of("서울특별시", "경기도"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isEqualTo(10);
    }

    @Test
    @DisplayName("공고 지역이 선호 지역 목록에 없으면 0점을 받는다")
    void 선호지역불일치시_0점() {
        // given
        BidNotice bid = bidNotice("부산광역시");
        CompanyProfileContext profile = profile(List.of("서울특별시"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isEqualTo(0);
    }

    @Test
    @DisplayName("선호 시·도가 시·군·구까지 적힌 공고 지역을 포함하면 만점을 받는다")
    void 선호_시도가_공고_시군구를_포함하면_만점() {
        // given
        BidNotice bid = bidNotice("경기도 수원시");
        CompanyProfileContext profile = profile(List.of("경기도"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isEqualTo(10);
        assertThat(result.reason()).isEqualTo("선호 지역 일치: 경기도 수원시");
    }

    @Test
    @DisplayName("예전 이름으로 저장된 선호 지역도 같은 지역으로 본다")
    void 예전_이름_선호지역도_일치() {
        // given
        BidNotice bid = bidNotice("전남광주통합특별시 여수시");
        CompanyProfileContext profile = profile(List.of("전라남도"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isEqualTo(10);
    }

    @Test
    @DisplayName("다른 시·도의 시·군·구 공고는 0점을 받는다")
    void 다른_시도_시군구면_0점() {
        // given
        BidNotice bid = bidNotice("경기도 수원시");
        CompanyProfileContext profile = profile(List.of("서울특별시"));

        // when
        ScoreResult result = rule.calculate(bid, RuleTestFixtures.company(), profile);

        // then
        assertThat(result.score()).isZero();
    }

    private BidNotice bidNotice(String region) {
        return BidNotice.create(new BidNoticeCreateCommand(
                "EXT-1", "G2B", "테스트 공고", null, null, region, null, null, null, null,
                null, null, null, null, null, null, 0, false));
    }

    private CompanyProfileContext profile(List<String> preferredRegions) {
        return new CompanyProfileContext(Set.of(), Set.of(), preferredRegions, null, null, null, List.of(), List.of(), Set.of());
    }
}
