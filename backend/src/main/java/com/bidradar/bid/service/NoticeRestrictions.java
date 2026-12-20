package com.bidradar.bid.service;

import com.bidradar.bid.domain.LicenseRestrictions;

/**
 * 수집에서 공고 하나에 붙일 참가 제한 정보.
 *
 * @param region   참가 가능 지역. null은 받지 못함(기존 값 유지), 빈 문자열은 제한 없음
 * @param licenses 면허제한. null은 받지 못함(기존 값 유지), 그룹이 비어 있으면 제한 없음
 */
public record NoticeRestrictions(String region, LicenseRestrictions licenses) {

    public static NoticeRestrictions unknown() {
        return new NoticeRestrictions(null, null);
    }
}
