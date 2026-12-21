package com.bidradar.match.service.eligibility;

import com.bidradar.auth.domain.User;
import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.company.domain.Company;
import com.bidradar.match.service.CompanyProfileContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RegionEligibilityRuleTest {

    private final RegionEligibilityRule rule = new RegionEligibilityRule();
    private final CompanyProfileContext profile =
            new CompanyProfileContext(Set.of(), Set.of(), List.of(), null, null, null, List.of(), List.of(), Set.of());

    @Test
    @DisplayName("지역 제한 정보를 받지 못했으면(null) 확인 필요다")
    void 미수집이면_확인필요() {
        EligibilityCheck result = rule.evaluate(bidNotice(null), company("서울특별시"), profile);

        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).isEqualTo("공고의 지역 제한 정보를 받지 못해 확인 필요");
    }

    @Test
    @DisplayName("지역 제한이 없으면(빈 문자열) 회사 소재지가 없어도 참가 가능하다")
    void 제한없으면_참가가능() {
        EligibilityCheck result = rule.evaluate(bidNotice(""), company(null), profile);

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).isEqualTo("지역 제한 없음");
    }

    @Test
    @DisplayName("회사 소재지가 참가 가능 지역과 같으면 참가 가능하다")
    void 같은_시도면_참가가능() {
        EligibilityCheck result = rule.evaluate(bidNotice("부산광역시"), company("부산광역시"), profile);

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).isEqualTo("참가 가능 지역: 부산광역시 / 회사 소재지 일치: 부산광역시");
    }

    @Test
    @DisplayName("회사 소재지가 다른 시·도면 참가 불가고 사유에 불일치를 남긴다")
    void 다른_시도면_참가불가() {
        EligibilityCheck result = rule.evaluate(bidNotice("부산광역시"), company("서울특별시"), profile);

        assertThat(result.status()).isEqualTo(EligibilityStatus.INELIGIBLE);
        assertThat(result.reason()).isEqualTo("참가 가능 지역: 부산광역시 / 회사 소재지 서울특별시와 불일치");
    }

    @Test
    @DisplayName("참가 가능 지역 여러 곳 중 하나에 회사 소재지가 있으면 참가 가능하다")
    void 여러_지역중_하나면_참가가능() {
        EligibilityCheck result = rule.evaluate(
                bidNotice("부산광역시, 울산광역시, 경상남도, 서울특별시"), company("서울특별시"), profile);

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.reason()).isEqualTo("참가 가능 지역: 부산광역시 외 3곳 / 회사 소재지 일치: 서울특별시");
    }

    @Test
    @DisplayName("시·군·구 단위 제한인데 회사 소재지가 같은 시·도까지만 있으면 확인 필요다")
    void 시군구_제한_같은_시도면_확인필요() {
        EligibilityCheck result = rule.evaluate(bidNotice("경기도 수원시"), company("경기도"), profile);

        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.reason()).isEqualTo("참가 가능 지역: 경기도 수원시 / 회사 소재지(경기도)의 시·군·구를 몰라 확인 필요");
    }

    @Test
    @DisplayName("시·도와 시·군·구가 섞인 제한에서 시·도 쪽이 일치하면 참가 가능하다")
    void 섞인_제한에서_시도_일치면_참가가능() {
        EligibilityCheck result = rule.evaluate(bidNotice("경기도 수원시, 전북특별자치도"), company("전북특별자치도"), profile);

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
    }

    @Test
    @DisplayName("예전 이름으로 저장된 회사 소재지도 같은 지역으로 본다")
    void 예전_이름도_같은_지역() {
        EligibilityCheck result = rule.evaluate(bidNotice("전남광주통합특별시 여수시"), company("전라남도"), profile);

        assertThat(result.reason()).contains("확인 필요");
    }

    @Test
    @DisplayName("회사 소재지를 설정하지 않았으면 확인 필요고 설정하라고 안내한다")
    void 소재지_미설정이면_확인필요() {
        EligibilityCheck result = rule.evaluate(bidNotice("부산광역시"), company(null), profile);

        assertThat(result.status()).isEqualTo(EligibilityStatus.NEEDS_CHECK);
        assertThat(result.profileRequired()).isTrue();
        assertThat(result.reason()).isEqualTo("참가 가능 지역: 부산광역시 / 회사 소재지를 설정하면 판정할 수 있습니다");
    }

    private static Company company(String region) {
        Company company = Company.create(User.create("owner@bidradar.com", "hash", "홍길동"), "테스트 회사");
        ReflectionTestUtils.setField(company, "region", region);
        return company;
    }

    private static BidNotice bidNotice(String regionRestriction) {
        BidNotice notice = BidNotice.create(new BidNoticeCreateCommand(
                "EXT-1", "G2B", "테스트 공고", null, null, null, null, null, null, null,
                null, null, null, null, null, null, 0, false));
        notice.updateRegionRestriction(regionRestriction);
        return notice;
    }
}
