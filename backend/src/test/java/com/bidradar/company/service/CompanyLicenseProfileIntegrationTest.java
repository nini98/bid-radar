package com.bidradar.company.service;

import com.bidradar.auth.domain.User;
import com.bidradar.code.domain.LicenseCode;
import com.bidradar.code.dto.response.LicenseCodeResponse;
import com.bidradar.code.service.CodeMapperImpl;
import com.bidradar.common.config.ClockConfig;
import com.bidradar.common.exception.ApiException;
import com.bidradar.common.response.ResultCode;
import com.bidradar.company.dto.request.CompanyProfileRequest;
import com.bidradar.company.dto.response.CompanyProfileResponse;
import com.bidradar.company.repository.CompanyLicenseRepository;
import com.bidradar.config.JpaConfig;
import com.bidradar.match.repository.MatchCalculationStatusRepository;
import com.bidradar.match.service.MatchCalculationService;
import com.bidradar.match.service.MatchCalculationStatusCoordinator;
import com.bidradar.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** 회사 보유 면허의 저장·조회를 실제 DB로 확인한다 (EPIC-02-company-license 시나리오 15~19) */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CompanyProfileService.class, CodeMapperImpl.class, CompanyProfileMapperImpl.class,
        MatchCalculationStatusCoordinator.class, JpaConfig.class, ClockConfig.class})
class CompanyLicenseProfileIntegrationTest extends IntegrationTestBase {

    @Autowired
    CompanyProfileService companyProfileService;

    @Autowired
    CompanyLicenseRepository companyLicenseRepository;

    @Autowired
    MatchCalculationStatusRepository matchCalculationStatusRepository;

    @Autowired
    TestEntityManager entityManager;

    // 재계산 잠금을 얻는 coordinator가 의존한다. 이 테스트는 계산을 하지 않는다
    @MockitoBean
    MatchCalculationService matchCalculationService;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = entityManager.persistAndFlush(User.create("license@bidradar.com", "hash", "홍길동")).getId();
        entityManager.persistAndFlush(LicenseCode.create("L001", "소프트웨어사업자"));
        entityManager.persistAndFlush(LicenseCode.create("L002", "정보통신공사업"));
    }

    @Test
    @DisplayName("고른 면허를 고른 순서대로 저장하고, 다시 조회해도 그대로 나온다")
    void 고른_순서대로_저장하고_다시_조회된다() {
        // when
        CompanyProfileResponse saved = companyProfileService.saveProfile(userId, request(List.of("L002", "L001")));
        entityManager.clear();
        CompanyProfileResponse reloaded = companyProfileService.getProfile(userId);

        // then
        assertThat(saved.licenses()).extracting(LicenseCodeResponse::code).containsExactly("L002", "L001");
        assertThat(reloaded.licenses()).extracting(LicenseCodeResponse::code, LicenseCodeResponse::name)
                .containsExactly(
                        tuple("L002", "정보통신공사업"),
                        tuple("L001", "소프트웨어사업자"));
    }

    @Test
    @DisplayName("같은 면허를 여러 번 보내도 한 번만 저장한다")
    void 같은_면허는_한_번만_저장() {
        // when
        CompanyProfileResponse saved = companyProfileService.saveProfile(userId, request(List.of("L001", "L001")));

        // then
        assertThat(saved.licenses()).extracting(LicenseCodeResponse::code).containsExactly("L001");
        assertThat(companyLicenseRepository.findByCompanyIdOrderByIdAsc(saved.id())).hasSize(1);
    }

    @Test
    @DisplayName("면허를 모두 지우고 저장하면 미설정 상태가 된다")
    void 모두_지우면_미설정() {
        // given
        companyProfileService.saveProfile(userId, request(List.of("L001")));
        finishCalculation();

        // when
        CompanyProfileResponse saved = companyProfileService.saveProfile(userId, request(List.of()));

        // then
        assertThat(saved.licenses()).isEmpty();
        assertThat(companyLicenseRepository.findByCompanyIdOrderByIdAsc(saved.id())).isEmpty();
    }

    @Test
    @DisplayName("후보에 없는 코드를 보내면 VALIDATION_ERROR이고 저장된 면허는 그대로다")
    void 없는_코드는_거절하고_기존값_유지() {
        // given
        CompanyProfileResponse before = companyProfileService.saveProfile(userId, request(List.of("L001")));
        finishCalculation();

        // when // then
        assertThatThrownBy(() -> companyProfileService.saveProfile(userId, request(List.of("L002", "NOPE"))))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getResultCode()).isEqualTo(ResultCode.VALIDATION_ERROR));
        assertThat(companyLicenseRepository.findByCompanyIdOrderByIdAsc(before.id()))
                .extracting(license -> license.getLicenseCode().getCode())
                .containsExactly("L001");
    }

    @Test
    @DisplayName("면허를 보내지 않아도 자격증 등 나머지 항목은 그대로 저장된다")
    void 면허_없이도_나머지_항목은_저장() {
        // when
        CompanyProfileResponse saved = companyProfileService.saveProfile(userId, new CompanyProfileRequest(
                "델타소프트", null, null, null, null, "서울특별시", null, null, null,
                List.of(), List.of(), List.of("정보처리기사"), null, List.of(), null,
                null, null, null));

        // then
        assertThat(saved.licenses()).isEmpty();
        assertThat(saved.certificates()).containsExactly("정보처리기사");
        assertThat(saved.region()).isEqualTo("서울특별시");
    }

    /** 저장마다 재계산 락을 잡으므로, 연속 저장 전에 이전 계산이 끝난 것처럼 락을 지운다 */
    private void finishCalculation() {
        matchCalculationStatusRepository.deleteAll();
        entityManager.flush();
    }

    private static CompanyProfileRequest request(List<String> licenseCodes) {
        return new CompanyProfileRequest(
                "델타소프트", null, null, null, null, null, null, null, null,
                List.of(), List.of(), List.of(), licenseCodes, List.of(), null,
                null, null, null);
    }
}
