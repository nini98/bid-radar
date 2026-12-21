package com.bidradar.match.service.eligibility;

import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.bid.domain.LicenseRestrictions.Group;
import com.bidradar.bid.domain.LicenseRestrictions.Industry;
import com.bidradar.bid.domain.LicenseRestrictions.License;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import com.bidradar.match.domain.EligibilityType;
import com.bidradar.match.service.CompanyProfileContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 업종(면허) 제한. 회사 보유 면허를 공고의 면허제한과 코드로 비교한다. 확실할 때만 가능·불가로 판정한다.
 * 그룹끼리는 "또는", 같은 그룹 안의 면허는 "모두 필요"이고, 허용 업종을 보유해도 그 면허를 보유한 것으로 본다.
 * 주력분야가 붙은 면허는 회사 주력분야를 모르므로 면허가 맞아도 "확인 필요"다 (docs/tasks/EPIC-04-match-eligibility.md).
 */
@Component
public class LicenseEligibilityRule implements EligibilityRule {

    private static final EligibilityType TYPE = EligibilityType.LICENSE;

    @Override
    public EligibilityCheck evaluate(BidNotice bid, Company company, CompanyProfileContext profile) {
        LicenseRestrictions restrictions = bid.getLicenseRestrictions();

        if (restrictions == null) {
            return EligibilityCheck.needsCheck(TYPE, "공고의 업종 제한 정보를 받지 못해 확인 필요");
        }
        if (restrictions.isEmpty()) {
            // 목록 API는 제한 있음(Y)인데 면허제한 조회에 행이 없으면 어떤 면허인지 몰라 판정할 수 없다
            if (isFlaggedRestricted(bid)) {
                return EligibilityCheck.needsCheck(TYPE, "업종 제한 있음 (면허 정보 없음) - 확인 필요");
            }
            return EligibilityCheck.eligible(TYPE, "업종 제한 없음");
        }

        String restrictionText = "제한 면허: " + restrictions.summarize();
        Set<String> held = profile.licenseCodes();
        if (held == null || held.isEmpty()) {
            return EligibilityCheck.profileRequired(TYPE,
                    restrictionText + " / 회사 보유 면허를 설정하면 판정할 수 있습니다");
        }

        List<GroupResult> results = restrictions.groups().stream()
                .map(group -> evaluate(group, held))
                .toList();

        // 판정이 가장 가까운 그룹을 사유로 쓴다: 일치 > 주력분야 확인 필요 > 일부 보유 > 불일치
        for (GroupResult result : results) {
            if (result.isFull() && !result.hasMainFields()) {
                return EligibilityCheck.eligible(TYPE,
                        restrictionText + " / 보유 면허 일치: " + String.join(" + ", result.matchedLabels()));
            }
        }
        for (GroupResult result : results) {
            if (result.isFull()) {
                return EligibilityCheck.needsCheck(TYPE,
                        restrictionText + " / 주력분야 확인 필요: " + result.mainFieldText());
            }
        }
        return results.stream()
                .filter(result -> !result.matchedLabels().isEmpty())
                .max(Comparator.comparingInt(result -> result.matchedLabels().size()))
                .map(partial -> EligibilityCheck.needsCheck(TYPE,
                        restrictionText + " / 일부만 보유, 부족: " + String.join(" + ", partial.missingNames())
                                + " - 확인 필요"))
                .orElseGet(() -> EligibilityCheck.ineligible(TYPE,
                        restrictionText + " / 보유 면허 불일치"));
    }

    private static GroupResult evaluate(Group group, Set<String> held) {
        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        List<License> mainFieldLicenses = new ArrayList<>();
        for (License license : group.licenses()) {
            String label = matchLabel(license, held);
            if (label == null) {
                missing.add(license.name());
                continue;
            }
            matched.add(label);
            if (!license.mainFields().isEmpty()) {
                mainFieldLicenses.add(license);
            }
        }
        return new GroupResult(matched, missing, mainFieldLicenses);
    }

    /** 보유했으면 사유에 쓸 이름, 아니면 null. 허용 업종으로 인정되면 "D(C의 허용 업종)" */
    private static String matchLabel(License license, Set<String> held) {
        if (license.code() != null && held.contains(license.code())) {
            return license.name();
        }
        for (Industry industry : license.permittedIndustries()) {
            if (industry.code() != null && held.contains(industry.code())) {
                return industry.name() + "(" + license.name() + "의 허용 업종)";
            }
        }
        return null;
    }

    private static boolean isFlaggedRestricted(BidNotice bid) {
        String flag = bid.getIndustryRestriction();
        return flag != null && "Y".equalsIgnoreCase(flag.trim());
    }

    private record GroupResult(List<String> matchedLabels, List<String> missingNames, List<License> mainFieldLicenses) {

        boolean isFull() {
            return missingNames.isEmpty() && !matchedLabels.isEmpty();
        }

        boolean hasMainFields() {
            return !mainFieldLicenses.isEmpty();
        }

        /** "C(포장공사 또는 도로공사 + 교량공사)" */
        String mainFieldText() {
            return mainFieldLicenses.stream()
                    .map(license -> license.name() + "(" + license.mainFields().stream()
                            .map(fields -> String.join(" + ", fields))
                            .collect(Collectors.joining(" 또는 ")) + ")")
                    .collect(Collectors.joining(", "));
        }
    }
}
