package com.bidradar.analysis.domain;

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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaConfig.class, ClockConfig.class})
class AnalysisEntityMappingTest extends IntegrationTestBase {

    @Autowired
    TestEntityManager entityManager;

    // AI Worker가 쓰는 값은 엔티티로 만들 수 없으므로 SQL로 직접 넣는다.
    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("새 분석 작업은 PENDING 상태로 저장된다")
    void 새_분석_작업은_PENDING으로_저장된다() {
        // given
        BidNotice bidNotice = saveBidNotice("A-1");

        // when
        AnalysisJob job = entityManager.persistAndFlush(AnalysisJob.create(bidNotice));
        entityManager.clear();

        // then
        assertThat(entityManager.find(AnalysisJob.class, job.getId()).getStatus())
                .isEqualTo(AnalysisJobStatus.PENDING);
    }

    @ParameterizedTest
    @EnumSource(value = AnalysisJobStatus.class, names = {"PENDING", "ANALYZING"})
    @DisplayName("같은 공고에 진행 중인 분석이 있으면 새 작업이 저장되지 않는다")
    void 진행_중인_분석이_있으면_새_작업이_저장되지_않는다(AnalysisJobStatus activeStatus) {
        // given
        BidNotice bidNotice = saveBidNotice("A-2");
        saveJob(bidNotice, activeStatus);

        // when // then
        assertThatThrownBy(() -> insertJob(bidNotice, AnalysisJobStatus.PENDING))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_analysis_jobs_active_bid_notice");
    }

    @ParameterizedTest
    @EnumSource(value = AnalysisJobStatus.class, names = {"COMPLETED", "PARTIAL", "FAILED"})
    @DisplayName("이전 분석이 끝났거나 실패했으면 새 작업을 저장할 수 있다")
    void 이전_분석이_끝났으면_새_작업을_저장할_수_있다(AnalysisJobStatus finishedStatus) {
        // given
        BidNotice bidNotice = saveBidNotice("A-3");
        saveJob(bidNotice, finishedStatus);

        // when
        AnalysisJob newJob = entityManager.persistAndFlush(AnalysisJob.create(bidNotice));

        // then
        assertThat(newJob.getId()).isNotNull();
    }

    @Test
    @DisplayName("다른 공고의 분석은 동시에 진행할 수 있다")
    void 다른_공고의_분석은_동시에_진행할_수_있다() {
        // given
        saveJob(saveBidNotice("A-4"), AnalysisJobStatus.ANALYZING);

        // when
        AnalysisJob otherJob = entityManager.persistAndFlush(AnalysisJob.create(saveBidNotice("A-5")));

        // then
        assertThat(otherJob.getId()).isNotNull();
    }

    @Test
    @DisplayName("AI Worker가 저장한 파일별 결과를 읽을 수 있다")
    void 파일별_결과를_읽을_수_있다() {
        // given
        BidNotice bidNotice = saveBidNotice("A-6");
        AnalysisJob job = saveJob(bidNotice, AnalysisJobStatus.COMPLETED);
        BidAttachment attachment = saveAttachment(bidNotice);

        // when
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO document_analyses (analysis_job_id, bid_attachment_id, status, is_truncated, created_at)
                VALUES (?, ?, 'SUCCESS', TRUE, now())
                RETURNING id
                """, Long.class, job.getId(), attachment.getId());
        DocumentAnalysis found = entityManager.find(DocumentAnalysis.class, id);

        // then
        assertThat(found.getStatus()).isEqualTo(DocumentAnalysisStatus.SUCCESS);
        assertThat(found.isTruncated()).isTrue();
    }

    @Test
    @DisplayName("이유가 없는 파일별 실패는 저장되지 않는다")
    void 이유가_없는_파일별_실패는_저장되지_않는다() {
        // given
        BidNotice bidNotice = saveBidNotice("A-7");
        AnalysisJob job = saveJob(bidNotice, AnalysisJobStatus.COMPLETED);
        BidAttachment attachment = saveAttachment(bidNotice);

        // when // then
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO document_analyses (analysis_job_id, bid_attachment_id, status, created_at)
                VALUES (?, ?, 'FAILED', now())
                """, job.getId(), attachment.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_document_analyses_status_consistency");
    }

    @Test
    @DisplayName("AI Worker가 저장한 공고 단위 결과를 읽을 수 있다")
    void 공고_단위_결과를_읽을_수_있다() {
        // given
        BidNotice bidNotice = saveBidNotice("A-8");
        AnalysisJob job = saveJob(bidNotice, AnalysisJobStatus.COMPLETED);

        // when
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO bid_analyses (bid_notice_id, analysis_job_id, report, analyzed_at, created_at, updated_at)
                VALUES (?, ?, '{"overview": {}}', now(), now(), now())
                RETURNING id
                """, Long.class, bidNotice.getId(), job.getId());
        BidAnalysis found = entityManager.find(BidAnalysis.class, id);

        // then
        assertThat(found.getAnalysisJob().getId()).isEqualTo(job.getId());
        assertThat(found.getReport()).isEqualTo("{\"overview\": {}}");
    }

    @Test
    @DisplayName("새 결과도 예전 방식 결과도 없는 공고 단위 결과는 저장되지 않는다")
    void 내용이_없는_공고_단위_결과는_저장되지_않는다() {
        // given
        BidNotice bidNotice = saveBidNotice("A-9");
        AnalysisJob job = saveJob(bidNotice, AnalysisJobStatus.COMPLETED);

        // when // then
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO bid_analyses (bid_notice_id, analysis_job_id, summary, analyzed_at, created_at, updated_at)
                VALUES (?, ?, '요약만', now(), now(), now())
                """, bidNotice.getId(), job.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_bid_analyses_has_result");
    }

    private BidNotice saveBidNotice(String externalNoticeId) {
        return entityManager.persistAndFlush(
                BidNotice.create(externalNoticeId, "G2B", "테스트 공고", BidStatus.OPEN));
    }

    private BidAttachment saveAttachment(BidNotice bidNotice) {
        return entityManager.persistAndFlush(
                BidAttachment.create(bidNotice, "제안요청서.hwp", "https://example.com/1"));
    }

    private AnalysisJob saveJob(BidNotice bidNotice, AnalysisJobStatus status) {
        return entityManager.find(AnalysisJob.class, insertJob(bidNotice, status));
    }

    private Long insertJob(BidNotice bidNotice, AnalysisJobStatus status) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO analysis_jobs (bid_notice_id, status, created_at, updated_at)
                VALUES (?, ?, now(), now())
                RETURNING id
                """, Long.class, bidNotice.getId(), status.name());
    }
}
