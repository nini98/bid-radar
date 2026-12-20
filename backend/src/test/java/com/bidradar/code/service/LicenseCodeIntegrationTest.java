package com.bidradar.code.service;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.bid.domain.LicenseRestrictions.Group;
import com.bidradar.bid.domain.LicenseRestrictions.Industry;
import com.bidradar.bid.domain.LicenseRestrictions.License;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.code.domain.LicenseCode;
import com.bidradar.code.dto.response.LicenseCodeResponse;
import com.bidradar.code.repository.LicenseCodeRepository;
import com.bidradar.common.config.ClockConfig;
import com.bidradar.config.JpaConfig;
import com.bidradar.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** 회사가 고를 면허 후보(license_codes)의 추가·검색과 V23의 기존 공고 채우기를 실제 DB로 확인한다 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CodeService.class, CodeMapperImpl.class, JpaConfig.class, ClockConfig.class})
class LicenseCodeIntegrationTest extends IntegrationTestBase {

    @Autowired
    CodeService codeService;

    @Autowired
    LicenseCodeRepository licenseCodeRepository;

    @Autowired
    TestEntityManager entityManager;

    @Test
    @DisplayName("처음 보는 면허만 추가하고, 이미 있는 면허는 그대로 둔다")
    void 처음_보는_면허만_추가() {
        // given
        codeService.registerLicenseCodes(Map.of("T001", "테스트면허가"));

        // when
        int added = codeService.registerLicenseCodes(names("T001", "다른이름", "T002", "테스트면허나"));

        // then
        assertThat(added).isEqualTo(1);
        assertThat(licenseCodeRepository.findByCodeIn(List.of("T001", "T002")))
                .extracting(LicenseCode::getCode, LicenseCode::getName)
                .containsExactlyInAnyOrder(
                        tuple("T001", "테스트면허가"),
                        tuple("T002", "테스트면허나"));
    }

    @Test
    @DisplayName("코드가 비었거나 너무 긴 행은 건너뛴다")
    void 형식이_어긋난_행은_건너뛴다() {
        // when
        int added = codeService.registerLicenseCodes(names(" ", "빈코드", "T".repeat(21), "긴코드", "T003", " "));

        // then
        assertThat(added).isZero();
    }

    @Test
    @DisplayName("이름이나 코드 일부로 찾고, 영문은 대소문자를 구분하지 않는다")
    void 이름이나_코드_일부로_검색() {
        // given
        codeService.registerLicenseCodes(names("T101", "테스트소프트웨어사업자", "T102", "테스트전기공사업", "T103", "TestCloud업"));

        // when // then
        assertThat(codeService.searchLicenses("소프트웨어")).extracting(LicenseCodeResponse::code).contains("T101")
                .doesNotContain("T102");
        assertThat(codeService.searchLicenses("T102")).extracting(LicenseCodeResponse::name).containsExactly("테스트전기공사업");
        assertThat(codeService.searchLicenses("testcloud")).extracting(LicenseCodeResponse::code).containsExactly("T103");
    }

    @Test
    @DisplayName("검색 결과는 최대 20개이고, 빈 검색어면 아무것도 돌려주지 않는다")
    void 최대_20개_빈검색어는_없음() {
        // given
        Map<String, String> many = new LinkedHashMap<>();
        IntStream.range(0, 25).forEach(i -> many.put("T2" + String.format("%02d", i), "검색제한면허" + i));
        codeService.registerLicenseCodes(many);

        // when // then
        assertThat(codeService.searchLicenses("검색제한면허")).hasSize(20);
        assertThat(codeService.searchLicenses("  ")).isEmpty();
        assertThat(codeService.searchLicenses(null)).isEmpty();
    }

    @Test
    @DisplayName("검색어의 %와 _는 글자 그대로 찾는다")
    void LIKE_특수문자는_글자_그대로() {
        // given
        codeService.registerLicenseCodes(names("T301", "특수문자없는면허"));

        // when // then
        assertThat(codeService.searchLicenses("%")).extracting(LicenseCodeResponse::code).doesNotContain("T301");
        assertThat(codeService.searchLicenses("_")).extracting(LicenseCodeResponse::code).doesNotContain("T301");
    }

    @Test
    @DisplayName("V23은 이미 저장된 공고의 제한 면허와 허용 업종을 후보에 채운다")
    void V23이_기존_공고에서_후보를_채운다() throws IOException {
        // given: 마이그레이션 이후에 저장된 공고라 후보에 없다
        BidNotice notice = BidNotice.create(new BidNoticeCreateCommand(
                "EXT-V23", "G2B", "테스트 공고", null, null, null, null, null, "Y", null,
                null, null, null, null, null, null, 0, false));
        notice.updateLicenseRestrictions(new LicenseRestrictions(List.of(
                new Group(1, List.of(new License("T401", "채우기면허", List.of(new Industry("T402", "채우기허용업종")), List.of()))))));
        entityManager.persistAndFlush(notice);

        // when: V23의 채우기 문장을 다시 실행한다
        entityManager.getEntityManager().createNativeQuery(backfillStatement()).executeUpdate();

        // then
        assertThat(licenseCodeRepository.findByCodeIn(List.of("T401", "T402")))
                .extracting(LicenseCode::getName)
                .containsExactlyInAnyOrder("채우기면허", "채우기허용업종");
    }

    private static String backfillStatement() throws IOException {
        String sql = new ClassPathResource("db/migration/V23__create_license_codes_and_company_licenses.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        String insert = sql.substring(sql.indexOf("INSERT INTO license_codes"));
        // 이미 후보에 있는 코드(다른 테스트가 추가한 것)와 겹쳐도 실패하지 않게 한다
        return insert.substring(0, insert.lastIndexOf(';')) + " ON CONFLICT (code) DO NOTHING";
    }

    private static Map<String, String> names(String... codeAndNames) {
        Map<String, String> names = new LinkedHashMap<>();
        for (int i = 0; i < codeAndNames.length; i += 2) {
            names.put(codeAndNames[i], codeAndNames[i + 1]);
        }
        return names;
    }
}
