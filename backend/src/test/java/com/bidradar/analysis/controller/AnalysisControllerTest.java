package com.bidradar.analysis.controller;

import com.bidradar.analysis.domain.AnalysisJobStatus;
import com.bidradar.analysis.domain.DocumentAnalysisStatus;
import com.bidradar.analysis.dto.response.AnalysisDetailResponse;
import com.bidradar.analysis.dto.response.AnalysisDocumentResponse;
import com.bidradar.analysis.dto.response.AnalysisSourceFileResponse;
import com.bidradar.analysis.dto.response.AnalysisJobResponse;
import com.bidradar.analysis.dto.response.AnalysisReportResponse;
import com.bidradar.analysis.dto.response.AnalysisRequestResponse;
import com.bidradar.analysis.dto.response.BidAnalysisResponse;
import com.bidradar.analysis.service.AnalysisQueryService;
import com.bidradar.analysis.service.AnalysisRequestService;
import com.bidradar.common.exception.ApiException;
import com.bidradar.common.response.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AnalysisController.class)
class AnalysisControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    AnalysisRequestService analysisRequestService;
    @MockitoBean
    AnalysisQueryService analysisQueryService;

    private static UsernamePasswordAuthenticationToken user() {
        return new UsernamePasswordAuthenticationToken(1L, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    @Test
    @DisplayName("POST /api/bids/{bidId}/analysis 는 만든 작업 번호와 대기 상태를 돌려준다")
    void 분석_요청() throws Exception {
        // given
        given(analysisRequestService.request(7L)).willReturn(new AnalysisRequestResponse(100L, AnalysisJobStatus.PENDING));

        // when // then
        mockMvc.perform(post("/api/bids/7/analysis").with(authentication(user())).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.header.resultCode").value("200"))
                .andExpect(jsonPath("$.data.jobId").value(100))
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @ParameterizedTest
    @EnumSource(value = ResultCode.class, names = {"ANALYSIS_IN_PROGRESS", "ANALYSIS_NO_TARGET", "NOT_FOUND"})
    @DisplayName("POST 거절은 공통 응답 형식과 해당 HTTP 상태로 돌려준다")
    void 분석_요청_거절(ResultCode resultCode) throws Exception {
        // given
        given(analysisRequestService.request(7L)).willThrow(new ApiException(resultCode));

        // when // then
        mockMvc.perform(post("/api/bids/7/analysis").with(authentication(user())).with(csrf()))
                .andExpect(status().is(Integer.parseInt(resultCode.getCode())))
                .andExpect(jsonPath("$.header.resultCode").value(resultCode.getCode()))
                .andExpect(jsonPath("$.header.resultMessage").value(resultCode.getMessage()))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    @DisplayName("POST는 CSRF 토큰 없이 거절된다")
    void 분석_요청_CSRF() throws Exception {
        mockMvc.perform(post("/api/bids/7/analysis").with(authentication(user())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/bids/{bidId}/analysis 는 최근 작업, 파일별 상태, 결과를 돌려준다")
    void 분석_조회() throws Exception {
        // given
        Instant requestedAt = Instant.parse("2026-12-19T03:00:00Z");
        given(analysisQueryService.get(7L)).willReturn(new AnalysisDetailResponse(
                true,
                new AnalysisJobResponse(101L, AnalysisJobStatus.PARTIAL, null, requestedAt, requestedAt.plusSeconds(20),
                        List.of(new AnalysisDocumentResponse(10L, "제안요청서.pdf", DocumentAnalysisStatus.SUCCESS, null, true),
                                new AnalysisDocumentResponse(11L, "공고문.pdf", null, null, null))),
                new BidAnalysisResponse(101L, requestedAt.plusSeconds(20),
                        new AnalysisReportResponse(
                                new AnalysisReportResponse.Overview("AI서버 구매", "서버를 납품합니다.", null, null, null, null),
                                List.of(new AnalysisReportResponse.Item("중소기업", "", List.of(10L))),
                                new AnalysisReportResponse.Evaluation(80, 20, List.of()),
                                List.of(), List.of(), null, List.of(), List.of(), List.of()),
                        List.of(new AnalysisSourceFileResponse(10L, "제안요청서.pdf", true, true, true))),
                false));

        // when // then
        mockMvc.perform(get("/api/bids/7/analysis").with(authentication(user())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.analyzable").value(true))
                .andExpect(jsonPath("$.data.latestJob.status").value("PARTIAL"))
                .andExpect(jsonPath("$.data.latestJob.requestedAt").value("2026-12-19T03:00:00Z"))
                .andExpect(jsonPath("$.data.latestJob.documents[0].isTruncated").value(true))
                .andExpect(jsonPath("$.data.latestJob.documents[1].status").value(nullValue()))
                .andExpect(jsonPath("$.data.result.sourceFiles[0].attachmentId").value(10))
                .andExpect(jsonPath("$.data.result.sourceFiles[0].fileName").value("제안요청서.pdf"))
                .andExpect(jsonPath("$.data.result.sourceFiles[0].superseded").value(true))
                .andExpect(jsonPath("$.data.result.jobId").value(101))
                .andExpect(jsonPath("$.data.result.sourceFiles[0].read").value(true))
                .andExpect(jsonPath("$.data.result.sourceFiles[0].isTruncated").value(true))
                .andExpect(jsonPath("$.data.result.report.overview.title").value("AI서버 구매"))
                .andExpect(jsonPath("$.data.result.report.disqualifiers[0].title").value("중소기업"))
                .andExpect(jsonPath("$.data.result.report.disqualifiers[0].sourceAttachmentIds[0]").value(10))
                .andExpect(jsonPath("$.data.result.report.evaluation.technicalWeight").value(80))
                .andExpect(jsonPath("$.data.hasOutdatedResult").value(false));
    }

    @Test
    @DisplayName("분석한 적 없는 공고는 latestJob과 result가 null이다")
    void 분석_조회_이력_없음() throws Exception {
        // given
        given(analysisQueryService.get(7L)).willReturn(new AnalysisDetailResponse(true, null, null, false));

        // when // then
        mockMvc.perform(get("/api/bids/7/analysis").with(authentication(user())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.latestJob").value(nullValue()))
                .andExpect(jsonPath("$.data.result").value(nullValue()));
    }
}
