package com.bidradar.match.event;

import com.bidradar.auth.domain.User;
import com.bidradar.auth.repository.UserRepository;
import com.bidradar.bid.event.BidNoticesCollectedEvent;
import com.bidradar.company.domain.Company;
import com.bidradar.company.repository.CompanyRepository;
import com.bidradar.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 대량 수집 재현 (Issue #80). 예전에는 공고마다 스레드풀(대기열 50)에 작업을 넣어 수백 건이 한꺼번에 오면
 * 거부됐다. 이제는 수집 스레드에서 차례로 계산하므로, 실제 계산으로 공고 수백 건×회사 2곳을 돌려
 * 모든 조합이 SUCCESS로 저장되는지 확인한다.
 *
 * {@code @SpringBootTest}는 롤백되지 않으므로 만든 데이터를 {@link #cleanUp()}에서 직접 지운다.
 */
@SpringBootTest
class BidMatchBatchRecalculationIntegrationTest extends IntegrationTestBase {

    private static final int BID_COUNT = 300;

    @Autowired
    ApplicationEventPublisher eventPublisher;
    @Autowired
    UserRepository userRepository;
    @Autowired
    CompanyRepository companyRepository;
    @Autowired
    JdbcTemplate jdbcTemplate;
    @Autowired
    ThreadPoolTaskExecutor matchTaskExecutor;

    private final String prefix = "BATCH-" + System.nanoTime() + "-";
    private final List<Long> companyIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM bid_match_results WHERE bid_notice_id IN "
                + "(SELECT id FROM bid_notices WHERE external_notice_id LIKE ?)", prefix + "%");
        companyIds.forEach(id -> jdbcTemplate.update("DELETE FROM bid_match_results WHERE company_id = ?", id));
        companyIds.forEach(companyRepository::deleteById);
        userIds.forEach(userRepository::deleteById);
        jdbcTemplate.update("DELETE FROM bid_notices WHERE external_notice_id LIKE ?", prefix + "%");
    }

    @Test
    @DisplayName("공고 300건×회사 2곳을 한 번에 받아도 수집 스레드에서 모두 계산해 SUCCESS로 저장하고 스레드풀은 쓰지 않는다")
    void 대량_공고를_모두_계산한다() {
        // given
        List<String> noticeIds = IntStream.range(0, BID_COUNT).mapToObj(i -> prefix + i).toList();
        noticeIds.forEach(id -> jdbcTemplate.update("""
                INSERT INTO bid_notices (external_notice_id, source, title, region, budget, status, notice_order,
                    bid_deadline, collected_at, created_at, updated_at)
                VALUES (?, 'G2B', '대량 재계산 공고', '서울특별시', 50000000, 'OPEN', 0, now() + interval '10 day', now(), now(), now())
                """, id));
        Company companyA = saveCompany("대량재계산회사A");
        Company companyB = saveCompany("대량재계산회사B");
        long completedBefore = matchTaskExecutor.getThreadPoolExecutor().getCompletedTaskCount();

        // when: 동기로 처리되므로 돌아오면 계산이 끝나 있다
        eventPublisher.publishEvent(new BidNoticesCollectedEvent(LocalDate.of(2026, 7, 27), noticeIds));

        // then
        for (Company company : List.of(companyA, companyB)) {
            assertThat(countResults(company.getId(), "SUCCESS")).isEqualTo(BID_COUNT);
            assertThat(countResults(company.getId(), "FAILED")).isZero();
        }
        assertThat(matchTaskExecutor.getThreadPoolExecutor().getCompletedTaskCount()).isEqualTo(completedBefore);
        assertThat(matchTaskExecutor.getActiveCount()).isZero();
    }

    private Integer countResults(Long companyId, String status) {
        return jdbcTemplate.queryForObject("""
                SELECT count(*) FROM bid_match_results r JOIN bid_notices b ON b.id = r.bid_notice_id
                WHERE r.company_id = ? AND r.status = ? AND b.external_notice_id LIKE ?
                """, Integer.class, companyId, status, prefix + "%");
    }

    private Company saveCompany(String name) {
        User user = userRepository.save(User.create("batch-" + System.nanoTime() + "@bidradar.com", "hash", name));
        userIds.add(user.getId());
        Company company = companyRepository.save(Company.create(user, name));
        companyIds.add(company.getId());
        return company;
    }
}
