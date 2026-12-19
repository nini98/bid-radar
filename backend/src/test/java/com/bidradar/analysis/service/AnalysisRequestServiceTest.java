package com.bidradar.analysis.service;

import com.bidradar.common.exception.ApiException;
import com.bidradar.common.response.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class AnalysisRequestServiceTest {

    @Mock
    AnalysisJobCreator analysisJobCreator;
    @Mock
    AnalysisMapper analysisMapper;
    @InjectMocks
    AnalysisRequestService service;

    @Test
    @DisplayName("동시 요청이 진행 중 작업 제약에 걸리면 이미 분석 중이라고 거절한다")
    void 동시_요청은_이미_분석_중으로_거절한다() {
        // given
        given(analysisJobCreator.create(1L)).willThrow(violation(
                "duplicate key value violates unique constraint \"uk_analysis_jobs_active_bid_notice\""));

        // when // then
        assertThatThrownBy(() -> service.request(1L))
                .isInstanceOf(ApiException.class)
                .extracting("resultCode").isEqualTo(ResultCode.ANALYSIS_IN_PROGRESS);
    }

    @Test
    @DisplayName("다른 제약 위반은 그대로 던진다")
    void 다른_제약_위반은_그대로_던진다() {
        // given
        given(analysisJobCreator.create(1L)).willThrow(violation("violates foreign key constraint"));

        // when // then
        assertThatThrownBy(() -> service.request(1L)).isInstanceOf(DataIntegrityViolationException.class);
    }

    private static DataIntegrityViolationException violation(String message) {
        return new DataIntegrityViolationException("could not execute statement", new SQLException(message));
    }
}
