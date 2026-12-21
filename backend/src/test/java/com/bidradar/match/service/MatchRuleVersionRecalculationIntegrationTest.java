package com.bidradar.match.service;

import com.bidradar.auth.domain.User;
import com.bidradar.auth.repository.UserRepository;
import com.bidradar.company.domain.Company;
import com.bidradar.company.repository.CompanyRepository;
import com.bidradar.match.domain.MatchRuleVersion;
import com.bidradar.match.repository.BidMatchResultRepository;
import com.bidradar.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 서버 시작 시 채점 규칙 버전 재계산 (Issue #92). 컨텍스트 기동 때 자동 실행은 테스트 설정에서 꺼 두고
 * {@code run()}을 직접 불러 실제 DB에서 확인한다. {@code @SpringBootTest}는 롤백되지 않으므로 만든 데이터를 직접 지운다.
 */
@SpringBootTest
class MatchRuleVersionRecalculationIntegrationTest extends IntegrationTestBase {

    private static final int BID_COUNT = 3;

    @Autowired
    BidMatchResultRepository bidMatchResultRepository;
    @Autowired
    CompanyRepository companyRepository;
    @Autowired
    UserRepository userRepository;
    @Autowired
    MatchCalculationStatusCoordinator matchCalculationStatusCoordinator;
    @Autowired
    CompanyMatchRecalculator companyMatchRecalculator;
    @Autowired
    JdbcTemplate jdbcTemplate;

    private final String prefix = "RULEVER-" + System.nanoTime() + "-";
    private final List<Long> companyIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> bidIds = new ArrayList<>();
    private MatchRuleVersionRecalculation recalculation;

    @BeforeEach
    void setUp() {
        // 다른 테스트가 남긴 예전 버전 결과가 없다는 전제를 확인해 둔다 (있으면 이 테스트의 대상 회사 수가 흔들린다)
        assertThat(bidMatchResultRepository.findCompanyIdsWithRuleVersionBelow(MatchRuleVersion.CURRENT)).isEmpty();
        IntStream.range(0, BID_COUNT).forEach(i -> bidIds.add(jdbcTemplate.queryForObject("""
                INSERT INTO bid_notices (external_notice_id, source, title, region, budget, status, notice_order,
                    bid_deadline, collected_at, created_at, updated_at)
                VALUES (?, 'G2B', '규칙 버전 재계산 공고', '서울특별시', 50000000, 'OPEN', 0,
                    now() + interval '10 day', now(), now(), now())
                RETURNING id
                """, Long.class, prefix + i)));
        recalculation = new MatchRuleVersionRecalculation(bidMatchResultRepository, companyRepository,
                matchCalculationStatusCoordinator, companyMatchRecalculator, Duration.ofMillis(10));
    }

    @AfterEach
    void cleanUp() {
        companyIds.forEach(id -> {
            jdbcTemplate.update("DELETE FROM bid_match_results WHERE company_id = ?", id);
            jdbcTemplate.update("DELETE FROM match_calculation_status WHERE company_id = ?", id);
        });
        companyIds.forEach(companyRepository::deleteById);
        userIds.forEach(userRepository::deleteById);
        jdbcTemplate.update("DELETE FROM bid_match_results WHERE bid_notice_id IN "
                + "(SELECT id FROM bid_notices WHERE external_notice_id LIKE ?)", prefix + "%");
        jdbcTemplate.update("DELETE FROM bid_notices WHERE external_notice_id LIKE ?", prefix + "%");
    }

    @Test
    @DisplayName("예전 버전 결과가 있는 회사만 다시 계산해 현재 버전으로 저장하고, 현재 버전뿐인 회사는 건드리지 않는다")
    void 예전버전_결과가_있는_회사만_다시_계산한다() {
        // given
        Company oldCompany = saveCompany("예전버전회사");
        Company currentCompany = saveCompany("현재버전회사");
        bidIds.forEach(bidId -> insertResult(bidId, oldCompany.getId(), 1));
        bidIds.forEach(bidId -> insertResult(bidId, currentCompany.getId(), MatchRuleVersion.CURRENT));

        // when
        recalculation.run();

        // then
        assertThat(countByVersion(oldCompany.getId(), 1)).isZero();
        assertThat(countByVersion(oldCompany.getId(), MatchRuleVersion.CURRENT)).isGreaterThanOrEqualTo(BID_COUNT);
        assertThat(calculationStatus(oldCompany.getId())).isEqualTo("DONE");
        // 프로필이 비어 채점할 조건이 없으므로 "점수 없음"(SUCCESS, 총점·등급 null)으로 바뀌고,
        // 공고의 참가 자격 정보를 받지 못한 상태라 자격은 "확인 필요"가 채워진다
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM bid_match_results
                WHERE company_id = ? AND status = 'SUCCESS' AND total_score IS NULL AND grade IS NULL
                  AND eligibility = 'NEEDS_CHECK' AND jsonb_array_length(eligibility_checks) = 2
                """, Integer.class, oldCompany.getId())).isGreaterThanOrEqualTo(BID_COUNT);

        assertThat(calculationStatus(currentCompany.getId())).isNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bid_match_results WHERE company_id = ? AND total_score = 50.00",
                Integer.class, currentCompany.getId())).isEqualTo(BID_COUNT);
    }

    @Test
    @DisplayName("다시 계산할 결과가 없으면 아무것도 하지 않는다")
    void 대상이_없으면_아무것도_하지_않는다() {
        // given
        Company company = saveCompany("재계산없음회사");
        bidIds.forEach(bidId -> insertResult(bidId, company.getId(), MatchRuleVersion.CURRENT));

        // when
        recalculation.run();

        // then
        assertThat(calculationStatus(company.getId())).isNull();
    }

    @Test
    @DisplayName("다른 재계산이 잠금을 쥔 회사는 건너뛰고 기존 결과를 그대로 둔다")
    void 다른_재계산이_진행중이면_건너뛴다() {
        // given
        Company company = saveCompany("재계산진행중회사");
        bidIds.forEach(bidId -> insertResult(bidId, company.getId(), 1));
        assertThat(matchCalculationStatusCoordinator.tryAcquireLock(company)).isPresent();

        // when
        recalculation.run();

        // then
        assertThat(countByVersion(company.getId(), 1)).isEqualTo(BID_COUNT);
        assertThat(calculationStatus(company.getId())).isEqualTo("IN_PROGRESS");
    }

    private void insertResult(Long bidId, Long companyId, int ruleVersion) {
        jdbcTemplate.update("""
                INSERT INTO bid_match_results (bid_notice_id, company_id, total_score, grade, status, rule_version,
                    eligibility, eligibility_checks, calculated_at, created_at)
                VALUES (?, ?, 50.00, 'NEED_REVIEW', 'SUCCESS', ?, ?, ?::jsonb, now(), now())
                """, bidId, companyId, ruleVersion,
                ruleVersion < 3 ? null : "ELIGIBLE", ruleVersion < 3 ? null : "[]");
    }

    private Integer countByVersion(Long companyId, int ruleVersion) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bid_match_results WHERE company_id = ? AND rule_version = ?",
                Integer.class, companyId, ruleVersion);
    }

    private String calculationStatus(Long companyId) {
        List<String> statuses = jdbcTemplate.queryForList(
                "SELECT status FROM match_calculation_status WHERE company_id = ?", String.class, companyId);
        return statuses.isEmpty() ? null : statuses.get(0);
    }

    private Company saveCompany(String name) {
        User user = userRepository.save(User.create("rulever-" + System.nanoTime() + "@bidradar.com", "hash", name));
        userIds.add(user.getId());
        Company company = companyRepository.save(Company.create(user, name));
        companyIds.add(company.getId());
        return company;
    }
}
