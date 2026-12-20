package com.bidradar.match.service;

import com.bidradar.auth.domain.User;
import com.bidradar.auth.repository.UserRepository;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.company.domain.Company;
import com.bidradar.company.repository.CompanyRepository;
import com.bidradar.match.repository.BidMatchResultRepository;
import com.bidradar.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 같은 공고×회사를 두 계산이 동시에 저장할 때를 실제 DB로 확인한다 (Issue #53).
 * {@code @SpringBootTest}는 롤백되지 않으므로 만든 데이터를 {@link #cleanUp()}에서 직접 지운다.
 */
@SpringBootTest
class MatchCalculationConcurrencyIntegrationTest extends IntegrationTestBase {

    @Autowired
    MatchCalculationService matchCalculationService;
    @Autowired
    BidMatchResultRepository bidMatchResultRepository;
    @Autowired
    BidNoticeRepository bidNoticeRepository;
    @Autowired
    CompanyRepository companyRepository;
    @Autowired
    UserRepository userRepository;
    @Autowired
    JdbcTemplate jdbcTemplate;
    @Autowired
    PlatformTransactionManager transactionManager;

    private final List<Long> bidIds = new ArrayList<>();
    private final List<Long> companyIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    @AfterEach
    void cleanUp() {
        executor.shutdownNow();
        companyIds.forEach(id -> jdbcTemplate.update("DELETE FROM bid_match_results WHERE company_id = ?", id));
        companyIds.forEach(id -> jdbcTemplate.update("DELETE FROM company_bid_preferences WHERE company_id = ?", id));
        companyIds.forEach(companyRepository::deleteById);
        userIds.forEach(userRepository::deleteById);
        bidIds.forEach(bidNoticeRepository::deleteById);
    }

    @Test
    @DisplayName("결과가 없는 조합을 두 계산이 동시에 처음 저장해도 둘 다 오류 없이 끝나고 결과는 SUCCESS 한 건이다")
    void 동시에_처음_저장해도_한_건이고_실패가_없다() throws Exception {
        Company company = saveCompany();
        for (int round = 0; round < 10; round++) {
            // given
            BidNotice bid = saveBid("동시 저장 " + round);
            CountDownLatch start = new CountDownLatch(1);

            // when
            Future<?> first = executor.submit(() -> calculateAfter(start, bid, company));
            Future<?> second = executor.submit(() -> calculateAfter(start, bid, company));
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);

            // then
            assertThat(jdbcTemplate.queryForList(
                    "SELECT status FROM bid_match_results WHERE bid_notice_id = ? AND company_id = ?",
                    String.class, bid.getId(), company.getId()))
                    .containsExactly("SUCCESS");
        }
    }

    @Test
    @DisplayName("같은 조합을 다른 트랜잭션이 잠그고 있으면 기다렸다가 풀린 뒤 저장하고, 다른 조합은 기다리지 않는다")
    void 같은_조합은_기다리고_다른_조합은_기다리지_않는다() throws Exception {
        // given
        Company company = saveCompany();
        BidNotice locked = saveBid("잠긴 공고");
        BidNotice other = saveBid("다른 공고");
        CountDownLatch lockHeld = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> holder = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            bidMatchResultRepository.lockPair(locked.getId().intValue(), company.getId().intValue());
            lockHeld.countDown();
            await(release);
        }));
        assertThat(lockHeld.await(10, TimeUnit.SECONDS)).isTrue();

        // when
        CompletableFuture<Void> waiting = CompletableFuture.runAsync(
                () -> matchCalculationService.calculateAndSave(locked, company), executor);
        matchCalculationService.calculateAndSave(other, company);

        // then: 다른 조합은 바로 저장되고, 잠긴 조합은 잠금이 풀릴 때까지 저장되지 않는다
        assertThat(countResults(other, company)).isEqualTo(1);
        Thread.sleep(500);
        assertThat(waiting).isNotDone();
        assertThat(countResults(locked, company)).isZero();

        release.countDown();
        holder.get(10, TimeUnit.SECONDS);
        waiting.get(10, TimeUnit.SECONDS);
        assertThat(countResults(locked, company)).isEqualTo(1);
    }

    @Test
    @DisplayName("계산을 시작할 때 넘긴 공고가 옛 값이어도 DB에 저장된 최신 공고 값으로 계산한다")
    void 옛_공고를_넘겨도_최신_공고로_계산한다() {
        // given: 마감 여유 7일을 원하는 회사, 마감 D-10으로 읽어 둔 공고. 그 사이 마감일이 내일로 바뀌었다
        Company company = saveCompany();
        jdbcTemplate.update("INSERT INTO company_bid_preferences (company_id, deadline_min_days, created_at, updated_at) "
                + "VALUES (?, 7, now(), now())", company.getId());
        BidNotice stale = saveBid("변경 전 공고");
        jdbcTemplate.update("UPDATE bid_notices SET bid_deadline = ? WHERE id = ?",
                LocalDateTime.now().plusDays(1), stale.getId());

        // when
        matchCalculationService.calculateAndSave(stale, company);

        // then: 넘겨받은 D-10이 아니라 DB의 내일 마감으로 계산해 마감 점수가 0점이다
        assertThat(deadlineScore(stale, company)).isZero();
    }

    private void calculateAfter(CountDownLatch start, BidNotice bid, Company company) {
        await(start);
        matchCalculationService.calculateAndSave(bid, company);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Integer countResults(BidNotice bid, Company company) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM bid_match_results WHERE bid_notice_id = ? AND company_id = ?",
                Integer.class, bid.getId(), company.getId());
    }

    private Integer deadlineScore(BidNotice bid, Company company) {
        return jdbcTemplate.queryForObject(
                "SELECT (rule ->> 'score')::numeric::int FROM bid_match_results r, "
                        + "jsonb_array_elements(r.matched_keywords) rule "
                        + "WHERE r.bid_notice_id = ? AND r.company_id = ? AND rule ->> 'ruleName' = 'deadline'",
                Integer.class, bid.getId(), company.getId());
    }

    private BidNotice saveBid(String title) {
        BidNotice bid = bidNoticeRepository.save(BidNotice.create(new BidNoticeCreateCommand(
                "CONC-" + System.nanoTime(), "G2B", title, "국토교통부", 50_000_000L, "서울특별시", "일반경쟁", "일반계약",
                null, null, LocalDateTime.now(), null, LocalDateTime.now().plusDays(10), null, null, null, 0, false)));
        bidIds.add(bid.getId());
        return bid;
    }

    private Company saveCompany() {
        User user = userRepository.save(User.create("conc-" + System.nanoTime() + "@bidradar.com", "hash", "동시성"));
        userIds.add(user.getId());
        Company company = companyRepository.save(Company.create(user, "동시성 테스트 회사"));
        companyIds.add(company.getId());
        return company;
    }
}
