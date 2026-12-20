package com.bidradar.match.service.rule;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import com.bidradar.match.service.CompanyProfileContext;
import com.bidradar.common.region.RegionMatch;
import com.bidradar.common.region.RegionNames;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 참가 가능 지역(나라장터 getBidPblancListInfoPrtcptPsblRgn)과 회사 소재지를 비교한다.
 * 참가 자격을 확인할 수 없으면 추천하지 않도록 0점을 준다 (docs/tasks/EPIC-02-region-restriction.md).
 */
@Component
public class RegionRestrictionRule implements ScoreRule {

    private static final String RULE_NAME = "regionRestriction";
    private static final int MAX_SCORE = 5;

    @Override
    public ScoreResult calculate(BidNotice bid, Company company, CompanyProfileContext profile) {
        String restriction = bid.getRegionRestriction();

        if (restriction == null) {
            return new ScoreResult(RULE_NAME, 0, 0, "지역 제한 정보 없음 (미수집, 채점 제외)", List.of());
        }
        List<String> allowed = RegionNames.split(restriction);
        if (allowed.isEmpty()) {
            return new ScoreResult(RULE_NAME, MAX_SCORE, MAX_SCORE, "지역 제한 없음", List.of());
        }

        String allowedText = "참가 가능 지역: " + RegionNames.summarize(allowed);
        String companyRegion = company.getRegion();
        if (companyRegion == null || companyRegion.isBlank()) {
            return new ScoreResult(RULE_NAME, 0, MAX_SCORE,
                    allowedText + " / 회사 소재지를 설정하면 판정할 수 있습니다", List.of());
        }

        boolean unknownDistrict = false;
        for (String region : allowed) {
            RegionMatch match = RegionNames.compare(region, companyRegion);
            if (match == RegionMatch.MATCH) {
                return new ScoreResult(RULE_NAME, MAX_SCORE, MAX_SCORE,
                        allowedText + " / 회사 소재지 일치: " + region, List.of(region));
            }
            unknownDistrict |= match == RegionMatch.UNKNOWN_DISTRICT;
        }
        if (unknownDistrict) {
            return new ScoreResult(RULE_NAME, 0, MAX_SCORE,
                    allowedText + " / 회사 소재지(" + companyRegion + ")의 시·군·구를 몰라 확인 필요", List.of());
        }
        return new ScoreResult(RULE_NAME, 0, MAX_SCORE,
                allowedText + " / 회사 소재지 " + companyRegion + "와 불일치", List.of());
    }
}
