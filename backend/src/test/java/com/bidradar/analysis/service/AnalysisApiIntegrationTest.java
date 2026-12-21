package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJobStatus;
import com.bidradar.analysis.domain.DocumentAnalysisStatus;
import com.bidradar.analysis.dto.response.AnalysisDetailResponse;
import com.bidradar.analysis.dto.response.AnalysisDocumentResponse;
import com.bidradar.analysis.dto.response.AnalysisReportResponse;
import com.bidradar.analysis.dto.response.AnalysisSourceFileResponse;
import com.bidradar.analysis.dto.response.AnalysisRequestResponse;
import com.bidradar.analysis.infra.AiWorkerClient;
import com.bidradar.common.exception.ApiException;
import com.bidradar.common.response.ResultCode;
import com.bidradar.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * 요청과 조회를 실제 DB로 확인한다. 다운로드와 AI Worker 호출은 가짜로 바꾸고, AI Worker가 쓰는 결과는 SQL로 넣는다.
 */
@SpringBootTest
class AnalysisApiIntegrationTest extends IntegrationTestBase {

    @Autowired
    AnalysisRequestService analysisRequestService;
    @Autowired
    AnalysisQueryService analysisQueryService;
    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ThreadPoolTaskScheduler taskScheduler;

    @MockitoBean
    AttachmentPreparationService attachmentPreparationService;
    @MockitoBean
    AiWorkerClient aiWorkerClient;

    Long noticeId;

    @BeforeEach
    void setUp() {
        noticeId = jdbcTemplate.queryForObject("""
                INSERT INTO bid_notices (external_notice_id, source, title, status, collected_at, created_at, updated_at)
                VALUES (?, 'G2B', '분석 API 테스트 공고', 'OPEN', now(), now(), now())
                RETURNING id
                """, Long.class, "T-API-" + System.nanoTime());
        given(attachmentPreparationService.prepare(anyLong(), any()))
                .willReturn(new AttachmentPreparation(List.of(), List.of()));
        given(aiWorkerClient.requestAnalysis(anyLong())).willReturn(true);
    }

    @AfterEach
    void cleanUp() {
        for (String sql : List.of(
                "DELETE FROM bid_analyses WHERE bid_notice_id = ?",
                "DELETE FROM document_analyses WHERE analysis_job_id IN (SELECT id FROM analysis_jobs WHERE bid_notice_id = ?)",
                "DELETE FROM analysis_job_attachments WHERE analysis_job_id IN (SELECT id FROM analysis_jobs WHERE bid_notice_id = ?)",
                "DELETE FROM analysis_jobs WHERE bid_notice_id = ?",
                "DELETE FROM bid_attachments WHERE bid_notice_id = ?",
                "DELETE FROM bid_notices WHERE id = ?")) {
            jdbcTemplate.update(sql, noticeId);
        }
    }

    @Test
    @DisplayName("요청하면 대기 중인 작업과 대상 파일이 기록되고, 커밋 뒤 AI Worker에 분석을 맡긴다")
    void 요청하면_작업과_대상이_기록되고_AI_Worker에_맡긴다() {
        // given
        Long notice = attachment("공고문.pdf");
        Long rfp = attachment("제안요청서.hwp");
        attachment("입찰서류양식.hwp");

        // when
        AnalysisRequestResponse response = analysisRequestService.request(noticeId);

        // then
        assertThat(response.status()).isEqualTo(AnalysisJobStatus.PENDING);
        assertThat(jdbcTemplate.queryForList("""
                SELECT bid_attachment_id FROM analysis_job_attachments WHERE analysis_job_id = ? ORDER BY priority
                """, Long.class, response.jobId())).containsExactly(rfp, notice);
        verify(aiWorkerClient, timeout(5000)).requestAnalysis(response.jobId());
    }

    @Test
    @DisplayName("동시에 여러 번 요청해도 작업은 하나만 생기고 나머지는 이미 분석 중으로 거절된다")
    void 동시_요청은_하나만_성공한다() throws Exception {
        // given
        attachment("제안요청서.pdf");
        int requests = 5;
        CyclicBarrier barrier = new CyclicBarrier(requests);
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        List<Future<Object>> results = new ArrayList<>();

        // when
        try {
            for (int i = 0; i < requests; i++) {
                results.add(pool.submit((Callable<Object>) () -> {
                    barrier.await();
                    try {
                        return analysisRequestService.request(noticeId);
                    } catch (ApiException e) {
                        return e.getResultCode();
                    }
                }));
            }
            List<Object> outcomes = new ArrayList<>();
            for (Future<Object> result : results) {
                outcomes.add(result.get());
            }

            // then
            assertThat(outcomes).filteredOn(AnalysisRequestResponse.class::isInstance).hasSize(1);
            assertThat(outcomes).filteredOn(ResultCode.class::isInstance)
                    .containsOnly(ResultCode.ANALYSIS_IN_PROGRESS).hasSize(requests - 1);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM analysis_jobs WHERE bid_notice_id = ?", Long.class, noticeId)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("분석할 수 있는 첨부파일이 없으면 작업을 만들지 않고, 조회에서도 분석할 수 없다고 알린다")
    void 분석할_파일이_없으면_작업을_만들지_않는다() {
        // given
        attachment("가격내역서.xlsx");

        // when // then
        assertThatThrownBy(() -> analysisRequestService.request(noticeId))
                .isInstanceOf(ApiException.class)
                .extracting("resultCode").isEqualTo(ResultCode.ANALYSIS_NO_TARGET);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM analysis_jobs WHERE bid_notice_id = ?", Long.class, noticeId)).isZero();
        assertThat(analysisQueryService.get(noticeId).analyzable()).isFalse();
    }

    @Test
    @DisplayName("한 번도 분석하지 않은 공고는 최근 작업과 결과가 모두 없다")
    void 분석한_적_없으면_둘_다_없다() {
        // given
        attachment("제안요청서.pdf");

        // when
        AnalysisDetailResponse response = analysisQueryService.get(noticeId);

        // then
        assertThat(response.analyzable()).isTrue();
        assertThat(response.latestJob()).isNull();
        assertThat(response.result()).isNull();
        assertThat(response.hasOutdatedResult()).isFalse();
    }

    @Test
    @DisplayName("진행 중에는 대상 파일 목록이 보이고 파일별 상태는 아직 없다")
    void 진행_중에는_대상_파일이_보인다() {
        // given
        Long rfp = attachment("제안요청서.pdf");
        Long jobId = analysisRequestService.request(noticeId).jobId();

        // when
        AnalysisDetailResponse response = analysisQueryService.get(noticeId);

        // then
        assertThat(response.latestJob().jobId()).isEqualTo(jobId);
        assertThat(response.latestJob().status()).isEqualTo(AnalysisJobStatus.PENDING);
        assertThat(response.latestJob().documents())
                .extracting(AnalysisDocumentResponse::attachmentId, AnalysisDocumentResponse::fileName,
                        AnalysisDocumentResponse::status, AnalysisDocumentResponse::isTruncated)
                .containsExactly(tuple(rfp, "제안요청서.pdf", null, null));
    }

    @Test
    @DisplayName("부분 완료면 파일별 성공·실패 이유와 잘림 여부, 이번 결과의 항목과 출처가 보인다")
    void 부분_완료면_파일별_결과와_새_결과가_보인다() {
        // given
        Long rfp = attachment("제안요청서.pdf");
        Long notice = attachment("공고문.pdf");
        Long jobId = finishedJob("PARTIAL", null, rfp, notice);
        successDocument(jobId, rfp, true);
        failedDocument(jobId, notice, "첨부파일을 받지 못했습니다.");
        bidAnalysis(jobId, "새 결과", "[{\"title\": \"중소기업\", \"detail\": \"\", \"sourceAttachmentIds\": [" + rfp + "]}]");

        // when
        AnalysisDetailResponse response = analysisQueryService.get(noticeId);

        // then
        assertThat(response.latestJob().status()).isEqualTo(AnalysisJobStatus.PARTIAL);
        assertThat(response.latestJob().documents())
                .extracting(AnalysisDocumentResponse::attachmentId, AnalysisDocumentResponse::status,
                        AnalysisDocumentResponse::errorMessage, AnalysisDocumentResponse::isTruncated)
                .containsExactly(
                        tuple(rfp, DocumentAnalysisStatus.SUCCESS, null, true),
                        tuple(notice, DocumentAnalysisStatus.FAILED, "첨부파일을 받지 못했습니다.", false));
        assertThat(response.result().jobId()).isEqualTo(jobId);
        assertThat(response.hasOutdatedResult()).isFalse();
        assertThat(response.result().report().overview().title()).isEqualTo("새 결과");
        assertThat(response.result().report().disqualifiers())
                .containsExactly(new AnalysisReportResponse.Item("중소기업", "", List.of(rfp)));
        assertThat(response.result().report().burdens()).isEmpty();
        assertThat(response.result().sourceFiles())
                .extracting(AnalysisSourceFileResponse::attachmentId, AnalysisSourceFileResponse::fileName,
                        AnalysisSourceFileResponse::superseded, AnalysisSourceFileResponse::read,
                        AnalysisSourceFileResponse::isTruncated)
                .containsExactly(tuple(rfp, "제안요청서.pdf", false, true, true),
                        tuple(notice, "공고문.pdf", false, false, false));
    }

    @Test
    @DisplayName("변경공고 뒤 다시 분석이 실패해도 이전 결과의 출처 파일이 이전 차수 첨부로 표시되어 보인다")
    void 변경공고_뒤_재분석이_실패해도_이전_결과의_출처가_보인다() {
        // given
        Long oldRfp = attachment("제안요청서.pdf");
        Long previousJobId = finishedJob("COMPLETED", null, oldRfp);
        successDocument(previousJobId, oldRfp, false);
        bidAnalysis(previousJobId, "이전 결과", "[]");
        jdbcTemplate.update("UPDATE bid_attachments SET superseded = TRUE WHERE id = ?", oldRfp);
        Long newRfp = attachment("제안요청서_변경.pdf");
        finishedJob("FAILED", "분석 서버에 연결하지 못했습니다.", newRfp);

        // when
        AnalysisDetailResponse response = analysisQueryService.get(noticeId);

        // then
        assertThat(response.latestJob().documents())
                .extracting(AnalysisDocumentResponse::attachmentId).containsExactly(newRfp);
        assertThat(response.result().sourceFiles())
                .extracting(AnalysisSourceFileResponse::attachmentId, AnalysisSourceFileResponse::fileName,
                        AnalysisSourceFileResponse::superseded)
                .containsExactly(tuple(oldRfp, "제안요청서.pdf", true));
    }

    @Test
    @DisplayName("변경공고 뒤 바뀐 첨부로 다시 분석해 성공하면 새 결과의 출처 파일은 이전 차수가 아니다")
    void 변경공고_뒤_재분석에_성공하면_출처가_현재_차수다() {
        // given
        Long oldRfp = attachment("제안요청서.pdf");
        Long previousJobId = finishedJob("COMPLETED", null, oldRfp);
        successDocument(previousJobId, oldRfp, false);
        bidAnalysis(previousJobId, "이전 결과", "[]");
        jdbcTemplate.update("UPDATE bid_attachments SET superseded = TRUE WHERE id = ?", oldRfp);
        Long newRfp = attachment("제안요청서_변경.pdf");
        Long newJobId = finishedJob("COMPLETED", null, newRfp);
        successDocument(newJobId, newRfp, false);
        bidAnalysis(newJobId, "새 결과", "[]");

        // when
        AnalysisDetailResponse response = analysisQueryService.get(noticeId);

        // then
        assertThat(response.result().jobId()).isEqualTo(newJobId);
        assertThat(response.result().sourceFiles())
                .extracting(AnalysisSourceFileResponse::attachmentId, AnalysisSourceFileResponse::superseded)
                .containsExactly(tuple(newRfp, false));
    }

    @Test
    @DisplayName("최근 분석이 실패해도 이전에 성공한 결과가 함께 보인다")
    void 최근_실패해도_이전_결과가_보인다() {
        // given
        Long rfp = attachment("제안요청서.pdf");
        Long previousJobId = finishedJob("COMPLETED", null, rfp);
        successDocument(previousJobId, rfp, false);
        bidAnalysis(previousJobId, "이전 결과", "[]");
        Long failedJobId = finishedJob("FAILED", "분석 서버에 연결하지 못했습니다.", rfp);

        // when
        AnalysisDetailResponse response = analysisQueryService.get(noticeId);

        // then
        assertThat(response.latestJob().jobId()).isEqualTo(failedJobId);
        assertThat(response.latestJob().errorMessage()).isEqualTo("분석 서버에 연결하지 못했습니다.");
        assertThat(response.result().jobId()).isEqualTo(previousJobId);
        assertThat(response.result().report().overview().title()).isEqualTo("이전 결과");
    }

    @Test
    @DisplayName("예전 방식 결과만 있으면 결과 대신 다시 분석이 필요하다고 알리고, 데이터는 남아 있다")
    void 예전_방식_결과는_숨기고_알린다() {
        // given
        Long rfp = attachment("제안요청서.pdf");
        Long jobId = finishedJob("COMPLETED", null, rfp);
        jdbcTemplate.update("""
                INSERT INTO bid_analyses (bid_notice_id, analysis_job_id, summary, qualification_requirements,
                    required_documents, risks, checklist, analyzed_at, created_at, updated_at)
                VALUES (?, ?, '예전 요약', '[]', '[]', '[]', '[]', now(), now(), now())
                """, noticeId, jobId);

        // when
        AnalysisDetailResponse response = analysisQueryService.get(noticeId);

        // then
        assertThat(response.result()).isNull();
        assertThat(response.hasOutdatedResult()).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT summary FROM bid_analyses WHERE bid_notice_id = ?", String.class, noticeId)).isEqualTo("예전 요약");
    }

    @Test
    @DisplayName("없는 공고는 요청과 조회 모두 404다")
    void 없는_공고는_404다() {
        assertThatThrownBy(() -> analysisRequestService.request(-1L))
                .isInstanceOf(ApiException.class).extracting("resultCode").isEqualTo(ResultCode.NOT_FOUND);
        assertThatThrownBy(() -> analysisQueryService.get(-1L))
                .isInstanceOf(ApiException.class).extracting("resultCode").isEqualTo(ResultCode.NOT_FOUND);
    }

    @Test
    @DisplayName("공고 수집이 외부 응답을 기다리며 멈춰도 멈춘 분석 정리가 돌 수 있게 스케줄러 스레드가 둘 이상이다")
    void 스케줄러_스레드가_둘_이상이다() {
        assertThat(taskScheduler.getPoolSize()).isGreaterThanOrEqualTo(2);
    }

    private Long attachment(String fileName) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO bid_attachments (bid_notice_id, file_name, download_url, is_downloaded, is_analyzed, created_at, updated_at)
                VALUES (?, ?, 'https://example.com/file', FALSE, FALSE, now(), now())
                RETURNING id
                """, Long.class, noticeId, fileName);
    }

    private Long finishedJob(String status, String errorMessage, Long... attachmentIds) {
        Long jobId = jdbcTemplate.queryForObject("""
                INSERT INTO analysis_jobs (bid_notice_id, status, error_message, finished_at, created_at, updated_at)
                VALUES (?, ?, ?, now(), now(), now())
                RETURNING id
                """, Long.class, noticeId, status, errorMessage);
        for (int i = 0; i < attachmentIds.length; i++) {
            jdbcTemplate.update("""
                    INSERT INTO analysis_job_attachments (analysis_job_id, bid_attachment_id, priority, created_at)
                    VALUES (?, ?, ?, now())
                    """, jobId, attachmentIds[i], i + 1);
        }
        return jobId;
    }

    private void successDocument(Long jobId, Long attachmentId, boolean truncated) {
        jdbcTemplate.update("""
                INSERT INTO document_analyses (analysis_job_id, bid_attachment_id, status, is_truncated, created_at)
                VALUES (?, ?, 'SUCCESS', ?, now())
                """, jobId, attachmentId, truncated);
    }

    private void failedDocument(Long jobId, Long attachmentId, String errorMessage) {
        jdbcTemplate.update("""
                INSERT INTO document_analyses (analysis_job_id, bid_attachment_id, status, error_message, created_at)
                VALUES (?, ?, 'FAILED', ?, now())
                """, jobId, attachmentId, errorMessage);
    }

    private void bidAnalysis(Long jobId, String title, String disqualifiers) {
        String report = """
                {"overview": {"title": "%s", "work": "하는 일", "amount": null, "period": null,
                              "awardMethod": null, "participation": null},
                 "disqualifiers": %s,
                 "evaluation": {"technicalWeight": null, "priceWeight": null, "items": []},
                 "schedule": [], "documentGroups": [], "documentsNote": null,
                 "burdens": [], "questions": [], "constructionDetails": []}
                """.formatted(title, disqualifiers);
        jdbcTemplate.update("DELETE FROM bid_analyses WHERE bid_notice_id = ?", noticeId);
        jdbcTemplate.update("""
                INSERT INTO bid_analyses (bid_notice_id, analysis_job_id, report, analyzed_at, created_at, updated_at)
                VALUES (?, ?, ?::jsonb, now(), now(), now())
                """, noticeId, jobId, report);
    }
}
