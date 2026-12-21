package com.bidradar.match.service.eligibility;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import com.bidradar.match.domain.EligibilityType;
import com.bidradar.match.service.CompanyProfileContext;
import com.bidradar.common.region.RegionMatch;
import com.bidradar.common.region.RegionNames;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 참가 가능 지역(나라장터 getBidPblancListInfoPrtcptPsblRgn)과 회사 소재지를 비교한다.
 * 확실할 때만 가능·불가로 판정하고, 모르면 확인 필요다 (docs/tasks/EPIC-04-match-eligibility.md).
 */
@Component
public class RegionEligibilityRule implements EligibilityRule {

    private static final EligibilityType TYPE = EligibilityType.REGION;

    @Override
    public EligibilityCheck evaluate(BidNotice bid, Company company, CompanyProfileContext profile) {
        String restriction = bid.getRegionRestriction();

        if (restriction == null) {
            return EligibilityCheck.needsCheck(TYPE, "공고의 지역 제한 정보를 받지 못해 확인 필요");
        }
        List<String> allowed = RegionNames.split(restriction);
        if (allowed.isEmpty()) {
            return EligibilityCheck.eligible(TYPE, "지역 제한 없음");
        }

        String allowedText = "참가 가능 지역: " + RegionNames.summarize(allowed);
        String companyRegion = company.getRegion();
        if (companyRegion == null || companyRegion.isBlank()) {
            return EligibilityCheck.profileRequired(TYPE,
                    allowedText + " / 회사 소재지를 설정하면 판정할 수 있습니다");
        }

        boolean unknownDistrict = false;
        for (String region : allowed) {
            RegionMatch match = RegionNames.compare(region, companyRegion);
            if (match == RegionMatch.MATCH) {
                return EligibilityCheck.eligible(TYPE,
                        allowedText + " / 회사 소재지 일치: " + region);
            }
            unknownDistrict |= match == RegionMatch.UNKNOWN_DISTRICT;
        }
        if (unknownDistrict) {
            return EligibilityCheck.needsCheck(TYPE,
                    allowedText + " / 회사 소재지(" + companyRegion + ")의 시·군·구를 몰라 확인 필요");
        }
        return EligibilityCheck.ineligible(TYPE,
                allowedText + " / 회사 소재지 " + companyRegion + "와 불일치");
    }
}
