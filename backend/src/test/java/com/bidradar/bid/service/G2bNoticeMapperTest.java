package com.bidradar.bid.service;

import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.infra.dto.G2bRegionRestrictionItem;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class G2bNoticeMapperTest {

    private final G2bNoticeMapper mapper = new G2bNoticeMapper(new ObjectMapper());

    @Test
    @DisplayName("건설 공고의 주공종명이 qualificationSummary로 매핑된다")
    void 건설_주공종명_매핑() {
        // given
        G2bNoticeItem item = item("상.하수도설비공사업", null, null);

        // when
        BidNoticeCreateCommand command = mapper.toCommand(item);

        // then
        assertThat(command.qualificationSummary()).isEqualTo("상.하수도설비공사업");
    }

    @Test
    @DisplayName("용역 공고의 공공조달분류명이 qualificationSummary로 매핑된다")
    void 용역_공공조달분류명_매핑() {
        // given
        G2bNoticeItem item = item(null, "건설폐기물처리서비스", null);

        // when
        BidNoticeCreateCommand command = mapper.toCommand(item);

        // then
        assertThat(command.qualificationSummary()).isEqualTo("건설폐기물처리서비스");
    }

    @Test
    @DisplayName("물품 공고의 세부품명이 qualificationSummary로 매핑된다")
    void 물품_세부품명_매핑() {
        // given
        G2bNoticeItem item = item(null, null, "사물함");

        // when
        BidNoticeCreateCommand command = mapper.toCommand(item);

        // then
        assertThat(command.qualificationSummary()).isEqualTo("사물함");
    }

    @Test
    @DisplayName("분류 필드가 모두 없으면 qualificationSummary는 null이다")
    void 분류필드_전부없으면_null() {
        // given
        G2bNoticeItem item = item(null, null, null);

        // when
        BidNoticeCreateCommand command = mapper.toCommand(item);

        // then
        assertThat(command.qualificationSummary()).isNull();
    }

    @Test
    @DisplayName("참가가능지역 행을 공고번호별로 제한순번 순서대로 이어 붙인다")
    void 참가가능지역을_공고별로_모은다() {
        // given
        List<G2bRegionRestrictionItem> rows = List.of(
                new G2bRegionRestrictionItem("R1", "000", "2", "울산광역시"),
                new G2bRegionRestrictionItem("R1", "000", "1", "부산광역시"),
                new G2bRegionRestrictionItem("R2", "000", "1", "경기도 수원시"));

        // when
        Map<String, Map<Integer, String>> result = mapper.toRegionRestrictions(rows);

        // then
        assertThat(result).containsExactlyInAnyOrderEntriesOf(Map.of(
                "R1", Map.of(0, "부산광역시, 울산광역시"),
                "R2", Map.of(0, "경기도 수원시")));
    }

    @Test
    @DisplayName("차수가 여러 개면 차수별로 따로 모으고, 같은 차수 안의 중복 지역은 하나로 둔다")
    void 차수별로_지역을_모은다() {
        // given
        List<G2bRegionRestrictionItem> rows = List.of(
                new G2bRegionRestrictionItem("R1", "000", "1", "부산광역시"),
                new G2bRegionRestrictionItem("R1", "001", "1", "경상남도"),
                new G2bRegionRestrictionItem("R1", "001", "2", "경상남도"));

        // when
        Map<String, Map<Integer, String>> result = mapper.toRegionRestrictions(rows);

        // then
        assertThat(result.get("R1")).containsExactlyInAnyOrderEntriesOf(Map.of(
                0, "부산광역시",
                1, "경상남도"));
    }

    private G2bNoticeItem item(String mainCnsttyNm, String pubPrcrmntClsfcNm, String dtilPrdctClsfcNoNm) {
        return new G2bNoticeItem(
                "R25BK00000001", "000", "테스트 공고", null, null, null, null, null, null, null,
                null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                mainCnsttyNm, pubPrcrmntClsfcNm, dtilPrdctClsfcNoNm);
    }
}
