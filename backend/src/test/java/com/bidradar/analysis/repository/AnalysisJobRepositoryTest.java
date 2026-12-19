package com.bidradar.analysis.repository;

import com.bidradar.analysis.domain.AnalysisJobAttachment;
import com.bidradar.analysis.domain.AnalysisJobStatus;
import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.BidStatus;
import com.bidradar.common.config.ClockConfig;
import com.bidradar.config.JpaConfig;
import com.bidradar.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaConfig.class, ClockConfig.class})
class AnalysisJobRepositoryTest extends IntegrationTestBase {

    static final Duration STALE_AFTER = Duration.ofMinutes(30);

    @Autowired
    AnalysisJobRepository analysisJobRepository;
    @Autowired
    AnalysisJobAttachmentRepository analysisJobAttachmentRepository;
    @Autowired
    TestEntityManager entityManager;
    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("AI Worker가 가져가지 않은 작업은 실패로 바꾸고 이유와 종료 시각을 남긴다")
    void 대기_중인_작업은_실패로_바꾼다() {
        // given
        Long jobId = insertJob(saveNotice("R-1"), AnalysisJobStatus.PENDING, Duration.ZERO);
        Instant now = Instant.parse("2026-12-19T05:00:00Z");

        // when
        int updated = analysisJobRepository.failIfPending(jobId, "분석 서버에 연결하지 못했습니다.", now);

        // then
        assertThat(updated).isEqualTo(1);
        assertThat(jdbcTemplate.queryForMap("SELECT status, error_message, finished_at FROM analysis_jobs WHERE id = ?", jobId))
                .containsEntry("status", "FAILED")
                .containsEntry("error_message", "분석 서버에 연결하지 못했습니다.")
                .containsKey("finished_at");
    }

    @ParameterizedTest
    @EnumSource(value = AnalysisJobStatus.class, names = {"ANALYZING", "COMPLETED", "PARTIAL", "FAILED"})
    @DisplayName("AI Worker가 이미 시작했거나 끝낸 작업은 실패로 덮어쓰지 않는다")
    void 시작했거나_끝낸_작업은_덮어쓰지_않는다(AnalysisJobStatus status) {
        // given
        Long jobId = insertJob(saveNotice("R-2"), status, Duration.ZERO);

        // when
        int updated = analysisJobRepository.failIfPending(jobId, "분석 서버에 연결하지 못했습니다.", Instant.now());

        // then
        assertThat(updated).isZero();
        assertThat(statusOf(jobId)).isEqualTo(status.name());
    }

    @Test
    @DisplayName("요청한 지 오래된 대기·분석 중 작업만 시간 초과로 바뀐다")
    void 오래된_진행_중_작업만_시간_초과로_바뀐다() {
        // given
        Long stalePending = insertJob(saveNotice("R-3"), AnalysisJobStatus.PENDING, Duration.ofMinutes(31));
        Long staleAnalyzing = insertJob(saveNotice("R-4"), AnalysisJobStatus.ANALYZING, Duration.ofMinutes(31));
        Long freshAnalyzing = insertJob(saveNotice("R-5"), AnalysisJobStatus.ANALYZING, Duration.ofMinutes(29));
        Long oldCompleted = insertJob(saveNotice("R-6"), AnalysisJobStatus.COMPLETED, Duration.ofMinutes(60));
        Instant now = Instant.now();

        // when
        int updated = analysisJobRepository.failStale(now.minus(STALE_AFTER), "분석이 제한 시간 안에 끝나지 않았습니다.", now);

        // then
        assertThat(updated).isEqualTo(2);
        assertThat(List.of(statusOf(stalePending), statusOf(staleAnalyzing), statusOf(freshAnalyzing), statusOf(oldCompleted)))
                .containsExactly("FAILED", "FAILED", "ANALYZING", "COMPLETED");
    }

    @Test
    @DisplayName("분석 대상 파일을 저장하고 우선순위 순으로 읽는다")
    void 대상_파일을_우선순위_순으로_읽는다() {
        // given
        BidNotice notice = saveNotice("R-7");
        Long jobId = insertJob(notice, AnalysisJobStatus.PENDING, Duration.ZERO);
        BidAttachment a = saveAttachment(notice);
        BidAttachment b = saveAttachment(notice);

        // when
        analysisJobAttachmentRepository.saveAll(List.of(
                AnalysisJobAttachment.create(jobId, a.getId(), 2), AnalysisJobAttachment.create(jobId, b.getId(), 1)));
        entityManager.flush();
        entityManager.clear();

        // then
        assertThat(analysisJobAttachmentRepository.findByIdAnalysisJobIdOrderByPriority(jobId))
                .extracting(t -> t.getId().getBidAttachmentId(), AnalysisJobAttachment::getPriority)
                .containsExactly(tuple(b.getId(), (short) 1), tuple(a.getId(), (short) 2));
    }

    @Test
    @DisplayName("공고의 가장 최근 작업을 찾는다")
    void 가장_최근_작업을_찾는다() {
        // given
        BidNotice notice = saveNotice("R-8");
        insertJob(notice, AnalysisJobStatus.COMPLETED, Duration.ofMinutes(10));
        Long latest = insertJob(notice, AnalysisJobStatus.FAILED, Duration.ZERO);

        // when // then
        assertThat(analysisJobRepository.findTopByBidNoticeIdOrderByIdDesc(notice.getId()))
                .get().extracting("id").isEqualTo(latest);
    }

    private String statusOf(Long jobId) {
        return jdbcTemplate.queryForObject("SELECT status FROM analysis_jobs WHERE id = ?", String.class, jobId);
    }

    private BidNotice saveNotice(String externalNoticeId) {
        return entityManager.persistAndFlush(BidNotice.create(externalNoticeId, "G2B", "테스트 공고", BidStatus.OPEN));
    }

    private BidAttachment saveAttachment(BidNotice notice) {
        return entityManager.persistAndFlush(BidAttachment.create(notice, "제안요청서.pdf", "https://example.com/1"));
    }

    private Long insertJob(BidNotice notice, AnalysisJobStatus status, Duration age) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO analysis_jobs (bid_notice_id, status, created_at, updated_at)
                VALUES (?, ?, now() - make_interval(secs => ?), now())
                RETURNING id
                """, Long.class, notice.getId(), status.name(), (double) age.toSeconds());
    }
}
