package com.bidradar.match.service.eligibility;

import com.bidradar.company.domain.Company;
import com.bidradar.auth.domain.User;
import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.bid.domain.LicenseRestrictions.Group;
import com.bidradar.bid.domain.LicenseRestrictions.Industry;
import com.bidradar.bid.domain.LicenseRestrictions.License;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.match.service.CompanyProfileContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class LicenseEligibilityRuleTest {

    private final LicenseEligibilityRule rule = new LicenseEligibilityRule();
    private final CompanyProfileContext profile =
            new CompanyProfileContext(Set.of(), Set.of(), List.of(), null, null, null, List.of(), List.of(), Set.of());

    @Test
    @DisplayName("면허제한이 없으면 참가 가능하다")
    void 면허제한_없으면_참가가능() {
        // given
        BidNotice bid = bidNotice("N", LicenseRestrictions.none());

        // when
        EligibilityCheck result = calculate(bid);

        // then
        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).isEqualTo("업종 제한 없음");
    }

    @Test
    @DisplayName("목록의 Y/N 표시가 비어 있어도 면허제한이 있으면 확인 필요다")
    void 표시가_비어도_면허제한이_있으면_확인필요() {
        // given
        BidNotice bid = bidNotice(null, restrictions(group(1, "소프트웨어사업자(컴퓨터관련서비스사업)")));

        // when
        EligibilityCheck result = calculate(bid);

        // then
        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.profileRequired()).isTrue();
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
        EligibilityCheck result = calculate(bid);

        // then
        assertThat(result.reason()).startsWith("제한 면허: 건축공사업 + 엔지니어링사업(구조) 또는 토목건축공사업 / ");
    }

    @Test
    @DisplayName("그룹이 4개 이상이면 처음 3개와 \"외 N개\"로 줄인다")
    void 그룹이_많으면_줄인다() {
        // given
        BidNotice bid = bidNotice("Y", restrictions(group(1, "A"), group(2, "B"), group(3, "C"), group(4, "D"), group(5, "E")));

        // when
        EligibilityCheck result = calculate(bid);

        // then
        assertThat(result.reason()).startsWith("제한 면허: A 또는 B 또는 C 외 2개 / ");
    }

    @Test
    @DisplayName("면허제한을 받지 못한 공고는 Y/N 표시와 관계없이 확인 필요다")
    void 받지_못하면_확인필요() {
        // given
        BidNotice bid = bidNotice("Y", null);

        // when
        EligibilityCheck result = calculate(bid);

        // then
        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).isEqualTo("공고의 업종 제한 정보를 받지 못해 확인 필요");
    }

    @Test
    @DisplayName("목록은 제한 있음(Y)인데 면허제한 행이 없으면 확인 필요다")
    void Y인데_면허행이_없으면_확인필요() {
        // given
        BidNotice bid = bidNotice("Y", LicenseRestrictions.none());

        // when
        EligibilityCheck result = calculate(bid);

        // then
        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).isEqualTo("업종 제한 있음 (면허 정보 없음) - 확인 필요");
    }

    // 그룹1: A(1) + B(2), 그룹2: C(3, 허용 업종 D(4))
    private static final License A = new License("1", "A", List.of(), List.of());
    private static final License B = new License("2", "B", List.of(), List.of());
    private static final License C = new License("3", "C", List.of(new Industry("4", "D")), List.of());
    private static final License C_WITH_MAIN_FIELD =
            new License("3", "C", List.of(new Industry("4", "D")), List.of(List.of("포장공사")));

    @Test
    @DisplayName("면허제한이 없으면 보유 면허와 관계없이 참가 가능하다")
    void 제한_없으면_보유면허와_무관하게_참가가능() {
        EligibilityCheck result = calculate(bidNotice("N", LicenseRestrictions.none()), "9");

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).isEqualTo("업종 제한 없음");
    }

    @Test
    @DisplayName("한 그룹의 면허를 보유하면 참가 가능하고 사유에 일치한 면허가 남는다")
    void 그룹_하나를_충족하면_참가가능() {
        EligibilityCheck result = calculate(sample(C), "3");

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).isEqualTo("제한 면허: A + B 또는 C / 보유 면허 일치: C");
    }

    @Test
    @DisplayName("같은 그룹의 면허를 모두 보유해야 그 그룹을 충족한다")
    void 같은_그룹_면허를_모두_보유하면_참가가능() {
        EligibilityCheck result = calculate(sample(C), "1", "2");

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).endsWith(" / 보유 면허 일치: A + B");
    }

    @Test
    @DisplayName("같은 그룹의 면허를 일부만 보유하면 부족한 면허를 알려 주고 확인 필요다")
    void 일부만_보유하면_확인필요() {
        EligibilityCheck result = calculate(sample(C), "1");

        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).isEqualTo("제한 면허: A + B 또는 C / 일부만 보유, 부족: B - 확인 필요");
    }

    @Test
    @DisplayName("제한 면허를 하나도 보유하지 않으면 참가 불가다")
    void 보유하지_않으면_불일치() {
        EligibilityCheck result = calculate(sample(C), "9");

        assertThat(result.status()).isEqualTo(EligibilityStatus.INELIGIBLE);
        assertThat(result.reason()).isEqualTo("제한 면허: A + B 또는 C / 보유 면허 불일치");
    }

    @Test
    @DisplayName("면허 대신 허용 업종을 보유해도 그 면허를 보유한 것으로 본다")
    void 허용_업종을_보유하면_일치() {
        EligibilityCheck result = calculate(sample(C), "4");

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).endsWith(" / 보유 면허 일치: D(C의 허용 업종)");
    }

    @Test
    @DisplayName("주력분야가 붙은 면허는 보유해도 주력분야 확인 필요다")
    void 주력분야가_붙으면_확인필요() {
        EligibilityCheck result = calculate(sample(C_WITH_MAIN_FIELD), "3");

        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).isEqualTo("제한 면허: A + B 또는 C / 주력분야 확인 필요: C(포장공사)");
    }

    @Test
    @DisplayName("주력분야 없이 충족한 그룹이 있으면 그 그룹으로 참가 가능하다")
    void 주력분야_없는_그룹을_충족하면_참가가능() {
        EligibilityCheck result = calculate(sample(C_WITH_MAIN_FIELD), "1", "2", "3");

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).endsWith(" / 보유 면허 일치: A + B");
    }

    @Test
    @DisplayName("주력분야 확인 필요가 일부 보유보다 먼저 사유로 나온다")
    void 주력분야_확인필요가_일부보유보다_우선() {
        EligibilityCheck result = calculate(sample(C_WITH_MAIN_FIELD), "1", "3");

        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).endsWith(" / 주력분야 확인 필요: C(포장공사)");
    }

    @Test
    @DisplayName("보유 면허가 있어도 면허제한을 받지 못한 공고는 확인 필요다")
    void 보유면허가_있어도_미수집이면_확인필요() {
        EligibilityCheck result = calculate(bidNotice("Y", null), "3");

        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).isEqualTo("공고의 업종 제한 정보를 받지 못해 확인 필요");
    }

    @Test
    @DisplayName("보유 면허가 있어도 Y인데 면허제한 행이 없으면 확인 필요다")
    void 보유면허가_있어도_Y인데_면허행이_없으면_확인필요() {
        EligibilityCheck result = calculate(bidNotice("Y", LicenseRestrictions.none()), "3");

        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).isEqualTo("업종 제한 있음 (면허 정보 없음) - 확인 필요");
    }

    private EligibilityCheck calculate(BidNotice bid, String... heldCodes) {
        CompanyProfileContext withLicenses = new CompanyProfileContext(
                Set.of(), Set.of(), List.of(), null, null, null, List.of(), List.of(), Set.of(heldCodes));
        return rule.evaluate(bid, Company.create(User.create("owner@bidradar.com", "hash", "홍길동"), "테스트 회사"), withLicenses);
    }

    private BidNotice sample(License groupTwoLicense) {
        return bidNotice("Y", restrictions(new Group(1, List.of(A, B)), new Group(2, List.of(groupTwoLicense))));
    }

    private EligibilityCheck calculate(BidNotice bid) {
        return rule.evaluate(bid, Company.create(User.create("owner@bidradar.com", "hash", "홍길동"), "테스트 회사"), profile);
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
                null, null, null, null, null, null, 0, false));
        bid.updateLicenseRestrictions(licenses);
        return bid;
    }
}
