package com.bidradar.common.region;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 지역 이름 비교. 나라장터 지역 이름은 "경기도"처럼 시·도만 오거나 "경기도 수원시"처럼 시·군·구까지 온다.
 * 회사 소재지·선호 지역은 시·도 단위로 고르지만, 예전 선택지(강원도 등)로 저장된 값이 남아 있을 수 있다.
 */
public final class RegionNames {

    /** 지역 이름을 이어 붙여 저장할 때의 구분자 (bid_notices.region_restriction) */
    public static final String DELIMITER = ", ";

    /** 예전 이름 → 현재 나라장터 이름. 2026-07 수집 데이터 기준 */
    private static final Map<String, String> SIDO_ALIASES = Map.of(
            "강원도", "강원특별자치도",
            "전라북도", "전북특별자치도",
            "전라남도", "전남광주통합특별시",
            "광주광역시", "전남광주통합특별시"
    );

    private RegionNames() {}

    /**
     * 시·도 하나로 검색할 때 같은 시·도로 볼 이름. 현재 이름이 먼저 오고 옛 이름이 뒤따른다.
     * 옛 이름을 넘겨도 현재 이름 기준으로 돌려준다 ("강원도" → [강원특별자치도, 강원도]).
     */
    public static List<String> sidoNames(String sido) {
        String current = SIDO_ALIASES.getOrDefault(sido.trim(), sido.trim());
        return Stream.concat(Stream.of(current), SIDO_ALIASES.entrySet().stream()
                        .filter(alias -> alias.getValue().equals(current))
                        .map(Map.Entry::getKey)
                        .sorted())
                .toList();
    }

    /** 저장된 지역 목록 문자열을 이름 목록으로 나눈다. 비어 있으면 빈 목록 */
    public static List<String> split(String joined) {
        if (joined == null || joined.isBlank()) return List.of();
        return Arrays.stream(joined.split(DELIMITER)).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public static String join(List<String> names) {
        return String.join(DELIMITER, names);
    }

    /** 3곳까지는 이름을 다 적고, 4곳 이상이면 "첫 지역 외 N곳"으로 줄인다 (화면의 표시 규칙과 같다) */
    public static String summarize(List<String> names) {
        if (names.size() <= 3) return String.join(DELIMITER, names);
        return names.get(0) + " 외 " + (names.size() - 1) + "곳";
    }

    /**
     * 공고의 참가 가능 지역 하나에 회사 소재지가 속하는지.
     * 시·군·구 단위 제한인데 회사 소재지가 같은 시·도까지만 있으면 판단할 수 없다.
     */
    public static RegionMatch compare(String allowed, String companyRegion) {
        Region target = Region.parse(allowed);
        Region company = Region.parse(companyRegion);
        if (target == null || company == null || !target.sido().equals(company.sido())) {
            return RegionMatch.MISMATCH;
        }
        if (target.district() == null) return RegionMatch.MATCH;
        if (company.district() == null) return RegionMatch.UNKNOWN_DISTRICT;
        return target.district().equals(company.district()) ? RegionMatch.MATCH : RegionMatch.MISMATCH;
    }

    /**
     * 선호 지역이 공고 지역을 포함하는지. 선호 "경기도"는 공고 "경기도 수원시"를 포함한다.
     * 선호 지역이 시·군·구까지 있으면 그 시·군·구와 같아야 한다.
     */
    public static boolean covers(String preferred, String target) {
        Region pref = Region.parse(preferred);
        Region bid = Region.parse(target);
        if (pref == null || bid == null || !pref.sido().equals(bid.sido())) return false;
        return pref.district() == null || pref.district().equals(bid.district());
    }

    private record Region(String sido, String district) {

        static Region parse(String name) {
            if (name == null || name.isBlank()) return null;
            String trimmed = name.trim();
            int space = trimmed.indexOf(' ');
            String sido = space < 0 ? trimmed : trimmed.substring(0, space);
            String district = space < 0 ? null : trimmed.substring(space + 1).trim();
            return new Region(SIDO_ALIASES.getOrDefault(sido, sido), district == null || district.isEmpty() ? null : district);
        }
    }
}
