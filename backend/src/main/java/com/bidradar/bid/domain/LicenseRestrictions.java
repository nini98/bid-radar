package com.bidradar.bid.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 공고의 면허제한. 그룹끼리는 "또는", 같은 그룹 안의 면허는 "모두 필요"로 본다 (나라장터 관례).
 * 그룹이 비어 있으면 제한 없음이다. 받지 못한 공고는 이 값 자체가 null이다.
 * bid_notices.license_restrictions(JSONB)에 그대로 저장된다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LicenseRestrictions(List<Group> groups) {

    private static final int SUMMARY_GROUP_LIMIT = 3;

    public LicenseRestrictions {
        groups = groups == null ? List.of() : List.copyOf(groups);
    }

    public static LicenseRestrictions none() {
        return new LicenseRestrictions(List.of());
    }

    @JsonIgnore
    public boolean isEmpty() {
        return groups.isEmpty();
    }

    /** "A 또는 B + C"처럼 요약한다. 그룹이 4개 이상이면 처음 3개와 "외 N개" */
    public String summarize() {
        String shown = groups.stream()
                .limit(SUMMARY_GROUP_LIMIT)
                .map(Group::summarize)
                .collect(Collectors.joining(" 또는 "));
        int rest = groups.size() - SUMMARY_GROUP_LIMIT;
        return rest > 0 ? shown + " 외 " + rest + "개" : shown;
    }

    /** 제한 면허와 허용 업종의 코드별 이름. 회사가 고를 수 있는 면허 후보에 추가할 때 쓴다 */
    public Map<String, String> namesByCode() {
        Map<String, String> names = new LinkedHashMap<>();
        for (Group group : groups) {
            for (License license : group.licenses()) {
                putIfPresent(names, license.code(), license.name());
                for (Industry industry : license.permittedIndustries()) {
                    putIfPresent(names, industry.code(), industry.name());
                }
            }
        }
        return names;
    }

    private static void putIfPresent(Map<String, String> names, String code, String name) {
        if (code != null && !code.isBlank() && name != null && !name.isBlank()) {
            names.putIfAbsent(code, name);
        }
    }

    /** 제한그룹. 안의 면허는 모두 필요하다 */
    public record Group(int groupNo, List<License> licenses) {
        public Group {
            licenses = licenses == null ? List.of() : List.copyOf(licenses);
        }

        String summarize() {
            return licenses.stream().map(License::name).collect(Collectors.joining(" + "));
        }
    }

    /**
     * @param permittedIndustries 면허 대신 인정하는 업종
     * @param mainFields          주력분야 제한. 바깥 목록은 "또는", 안쪽 목록은 "모두 필요"
     */
    public record License(String code, String name, List<Industry> permittedIndustries, List<List<String>> mainFields) {
        public License {
            permittedIndustries = permittedIndustries == null ? List.of() : List.copyOf(permittedIndustries);
            mainFields = mainFields == null ? List.of() : mainFields.stream().map(List::copyOf).toList();
        }
    }

    public record Industry(String code, String name) {
    }
}
