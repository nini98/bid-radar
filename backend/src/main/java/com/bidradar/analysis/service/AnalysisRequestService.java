package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJob;
import com.bidradar.analysis.dto.response.AnalysisRequestResponse;
import com.bidradar.common.exception.ApiException;
import com.bidradar.common.response.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalysisRequestService {

    private static final String ACTIVE_JOB_CONSTRAINT = "uk_analysis_jobs_active_bid_notice";

    private final AnalysisJobCreator analysisJobCreator;
    private final AnalysisMapper analysisMapper;

    /**
     * 작업을 만들고 바로 돌아온다. 다운로드와 AI Worker 호출은 커밋 뒤 {@code AnalysisRequestedEventListener}가 시작한다.
     * 트랜잭션 밖에서 제약 위반을 받아야 롤백된 트랜잭션을 다시 커밋하려다 실패하지 않으므로 생성은 별도 클래스에 둔다.
     */
    public AnalysisRequestResponse request(Long bidNoticeId) {
        try {
            AnalysisJob job = analysisJobCreator.create(bidNoticeId);
            log.info("분석 요청: bidNoticeId={}, analysisJobId={}", bidNoticeId, job.getId());
            return analysisMapper.toRequestResponse(job);
        } catch (DataIntegrityViolationException e) {
            // 진행 중 작업 확인을 동시에 통과한 요청은 DB의 공고당 진행 중 작업 1개 제약에 걸린다.
            if (isActiveJobConflict(e)) {
                throw new ApiException(ResultCode.ANALYSIS_IN_PROGRESS);
            }
            throw e;
        }
    }

    private static boolean isActiveJobConflict(DataIntegrityViolationException e) {
        Throwable cause = e.getMostSpecificCause();
        return cause.getMessage() != null && cause.getMessage().contains(ACTIVE_JOB_CONSTRAINT);
    }
}
