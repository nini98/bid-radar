package com.bidradar.bid.dto.response;

import com.bidradar.bid.domain.LicenseRestrictions;

import java.util.List;

/** 면허제한 그룹. 그룹끼리는 "또는", 그룹 안의 면허는 "모두 필요" */
public record LicenseGroupResponse(int groupNo, List<License> licenses) {

    /**
     * @param permittedIndustries 면허 대신 인정하는 업종
     * @param mainFields          주력분야 제한. 바깥 목록은 "또는", 안쪽 목록은 "모두 필요"
     */
    public record License(String code, String name, List<Industry> permittedIndustries, List<List<String>> mainFields) {
    }

    public record Industry(String code, String name) {
    }

    /** null(받지 못함)은 null, 제한 없음은 빈 목록 */
    public static List<LicenseGroupResponse> from(LicenseRestrictions restrictions) {
        if (restrictions == null) return null;
        return restrictions.groups().stream()
                .map(group -> new LicenseGroupResponse(group.groupNo(), group.licenses().stream()
                        .map(license -> new License(license.code(), license.name(),
                                license.permittedIndustries().stream()
                                        .map(industry -> new Industry(industry.code(), industry.name()))
                                        .toList(),
                                license.mainFields()))
                        .toList()))
                .toList();
    }
}
