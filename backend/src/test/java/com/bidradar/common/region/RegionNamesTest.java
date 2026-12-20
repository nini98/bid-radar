package com.bidradar.common.region;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RegionNamesTest {

    @ParameterizedTest(name = "제한 \"{0}\" / 회사 \"{1}\" → {2}")
    @CsvSource({
            "부산광역시, 부산광역시, MATCH",
            "부산광역시, 서울특별시, MISMATCH",
            "경기도 수원시, 경기도, UNKNOWN_DISTRICT",
            "경기도 수원시, 서울특별시, MISMATCH",
            "경기도 수원시, 경기도 수원시, MATCH",
            "경기도 수원시, 경기도 화성시, MISMATCH",
            // 예전 이름으로 저장된 회사 소재지도 같은 시·도로 본다
            "강원특별자치도, 강원도, MATCH",
            "전북특별자치도, 전라북도, MATCH",
            "전남광주통합특별시 여수시, 전라남도, UNKNOWN_DISTRICT",
            "전남광주통합특별시, 광주광역시, MATCH",
    })
    @DisplayName("참가 가능 지역과 회사 소재지를 비교한다")
    void compare(String allowed, String companyRegion, RegionMatch expected) {
        assertThat(RegionNames.compare(allowed, companyRegion)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "선호 \"{0}\" / 공고 \"{1}\" → {2}")
    @CsvSource({
            "경기도, 경기도 수원시, true",
            "경기도, 경기도, true",
            "서울특별시, 경기도 수원시, false",
            "전라남도, 전남광주통합특별시 여수시, true",
            "경기도 수원시, 경기도 화성시, false",
    })
    @DisplayName("선호 지역이 공고 지역을 포함하는지 판단한다")
    void covers(String preferred, String target, boolean expected) {
        assertThat(RegionNames.covers(preferred, target)).isEqualTo(expected);
    }

    @Test
    @DisplayName("시·도로 검색할 이름은 현재 이름이 먼저 오고 옛 이름이 뒤따르며, 옛 이름을 넘겨도 같다")
    void sidoNames() {
        assertThat(RegionNames.sidoNames("경기도")).containsExactly("경기도");
        assertThat(RegionNames.sidoNames("강원특별자치도")).containsExactly("강원특별자치도", "강원도");
        assertThat(RegionNames.sidoNames("강원도")).containsExactly("강원특별자치도", "강원도");
        assertThat(RegionNames.sidoNames("전남광주통합특별시")).containsExactly("전남광주통합특별시", "광주광역시", "전라남도");
    }

    @Test
    @DisplayName("3곳까지는 모두 적고, 4곳 이상이면 첫 지역 외 N곳으로 줄인다")
    void summarize() {
        assertThat(RegionNames.summarize(List.of("부산광역시", "울산광역시", "경상남도"))).isEqualTo("부산광역시, 울산광역시, 경상남도");
        assertThat(RegionNames.summarize(List.of("가", "나", "다", "라"))).isEqualTo("가 외 3곳");
    }

    @Test
    @DisplayName("저장된 지역 목록 문자열을 나누고, 비어 있으면 빈 목록이다")
    void split() {
        assertThat(RegionNames.split("부산광역시, 경기도 수원시")).containsExactly("부산광역시", "경기도 수원시");
        assertThat(RegionNames.split("")).isEmpty();
        assertThat(RegionNames.split(null)).isEmpty();
    }
}
