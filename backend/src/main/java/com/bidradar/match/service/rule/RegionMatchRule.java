package com.bidradar.match.service.rule;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import com.bidradar.match.service.CompanyProfileContext;
import com.bidradar.common.region.RegionNames;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class RegionMatchRule implements ScoreRule {

    private static final String RULE_NAME = "regionMatch";
    private static final int MAX_SCORE = 10;

    @Override
    public ScoreResult calculate(BidNotice bid, Company company, CompanyProfileContext profile) {
        List<String> preferredRegions = profile.preferredRegions();

        if (preferredRegions == null || preferredRegions.isEmpty()) {
            return new ScoreResult(RULE_NAME, MAX_SCORE, MAX_SCORE, "선호 지역 미설정", List.of());
        }
        String region = bid.getRegion();
        if (region == null || region.isBlank()) {
            return new ScoreResult(RULE_NAME, MAX_SCORE, MAX_SCORE, "공고 지역 정보 없음", List.of());
        }
        // 선호 "경기도"는 공고 "경기도 수원시"를 포함한다. 예전 이름(강원도 등)으로 저장된 선호도 같은 지역으로 본다
        for (String preferred : preferredRegions) {
            if (RegionNames.covers(preferred, region)) {
                return new ScoreResult(RULE_NAME, MAX_SCORE, MAX_SCORE, "선호 지역 일치: " + region, List.of(region));
            }
        }
        return new ScoreResult(RULE_NAME, 0, MAX_SCORE, "선호 지역과 불일치", List.of());
    }
}
