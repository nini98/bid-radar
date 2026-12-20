package com.bidradar.match.service.rule;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.bid.domain.LicenseRestrictions.Group;
import com.bidradar.bid.domain.LicenseRestrictions.License;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.match.service.CompanyProfileContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class IndustryRestrictionRuleTest {

    private final IndustryRestrictionRule rule = new IndustryRestrictionRule();
    private final CompanyProfileContext profile =
            new CompanyProfileContext(Set.of(), Set.of(), List.of(), null, null, null, List.of(), List.of());

    @Test
    @DisplayName("면허제한이 없으면 만점이다")
    void 면허제한_없으면_만점() {
        // given
        BidNotice bid = bidNotice("N", LicenseRestrictions.none());

        // when
        ScoreResult result = calculate(bid);

        // then
        assertThat(result.score()).isEqualTo(10);
        assertThat(result.maxScore()).isEqualTo(10);
        assertThat(result.reason()).isEqualTo("업종 제한 없음");
    }

    @Test
    @DisplayName("목록의 Y/N 표시가 비어 있어도 면허제한이 있으면 0점이다 (기존에 만점이던 경우)")
    void 표시가_비어도_면허제한이_있으면_0점() {
        // given
        BidNotice bid = bidNotice(null, restrictions(group(1, "소프트웨어사업자(컴퓨터관련서비스사업)")));

        // when
        ScoreResult result = calculate(bid);

        // then
        assertThat(result.score()).isZero();
        assertThat(result.maxScore()).isEqualTo(10);
        assertThat(result.reason()).isEqualTo(
                "제한 면허: 소프트웨어사업자(컴퓨터관련서비스사업) / 회사 보유 면허를 설정하면 판정할 수 있습니다");
    }

    @Test
    @DisplayName("그룹끼리는 \"또는\", 같은 그룹 안의 면허는 \"+\"로 사유에 적는다")
    void 그룹은_또는_그룹안은_더하기() {
        // given
        BidNotice bid = bidNotice("Y", restrictions(
                group(1, "건축공사업", "엔지니어링사업(구조)"),
                group(2, "토목건축공사업")));

        // when
        ScoreResult result = calculate(bid);

        // then
        assertThat(result.reason()).startsWith("제한 면허: 건축공사업 + 엔지니어링사업(구조) 또는 토목건축공사업 / ");
    }

    @Test
    @DisplayName("그룹이 4개 이상이면 처음 3개와 \"외 N개\"로 줄인다")
    void 그룹이_많으면_줄인다() {
        // given
        BidNotice bid = bidNotice("Y", restrictions(group(1, "A"), group(2, "B"), group(3, "C"), group(4, "D"), group(5, "E")));

        // when
        ScoreResult result = calculate(bid);

        // then
        assertThat(result.reason()).startsWith("제한 면허: A 또는 B 또는 C 외 2개 / ");
    }

    @Test
    @DisplayName("면허제한을 받지 못한 공고는 Y/N 표시와 관계없이 채점에서 뺀다")
    void 받지_못하면_채점_제외() {
        // given
        BidNotice bid = bidNotice("Y", null);

        // when
        ScoreResult result = calculate(bid);

        // then
        assertThat(result.score()).isZero();
        assertThat(result.maxScore()).isZero();
        assertThat(result.reason()).isEqualTo("업종 제한 정보 없음 (미수집, 채점 제외)");
    }

    @Test
    @DisplayName("목록은 제한 있음(Y)인데 면허제한 행이 없으면 확인 필요로 0점이다")
    void Y인데_면허행이_없으면_확인필요() {
        // given
        BidNotice bid = bidNotice("Y", LicenseRestrictions.none());

        // when
        ScoreResult result = calculate(bid);

        // then
        assertThat(result.score()).isZero();
        assertThat(result.maxScore()).isEqualTo(10);
        assertThat(result.reason()).isEqualTo("업종 제한 있음 (면허 정보 없음) - 확인 필요");
    }

    private ScoreResult calculate(BidNotice bid) {
        return rule.calculate(bid, RuleTestFixtures.company(), profile);
    }

    private static LicenseRestrictions restrictions(Group... groups) {
        return new LicenseRestrictions(List.of(groups));
    }

    private static Group group(int groupNo, String... names) {
        return new Group(groupNo, java.util.Arrays.stream(names)
                .map(name -> new License(null, name, List.of(), List.of()))
                .toList());
    }

    private BidNotice bidNotice(String industryFlag, LicenseRestrictions licenses) {
        BidNotice bid = BidNotice.create(new BidNoticeCreateCommand(
                "EXT-1", "G2B", "테스트 공고", null, null, null, null, null, industryFlag, null,
                null, null, null, null, null, null));
        bid.updateLicenseRestrictions(licenses);
        return bid;
    }
}
