package com.bidradar.analysis.repository;

import com.bidradar.analysis.domain.AnalysisJob;
import com.bidradar.analysis.domain.AnalysisJobStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;

public interface AnalysisJobRepository extends JpaRepository<AnalysisJob, Long> {

    boolean existsByBidNoticeIdAndStatusIn(Long bidNoticeId, Collection<AnalysisJobStatus> statuses);

    Optional<AnalysisJob> findTopByBidNoticeIdOrderByIdDesc(Long bidNoticeId);

    /**
     * AI Worker가 아직 가져가지 않은 작업만 실패로 바꾼다. 이미 분석을 시작했거나 끝낸 작업은 0건 갱신으로 그대로 둔다.
     */
    @Modifying
    @Query("""
            UPDATE AnalysisJob j
            SET j.status = com.bidradar.analysis.domain.AnalysisJobStatus.FAILED,
                j.errorMessage = :errorMessage,
                j.finishedAt = :now,
                j.updatedAt = :now
            WHERE j.id = :id
              AND j.status = com.bidradar.analysis.domain.AnalysisJobStatus.PENDING
            """)
    int failIfPending(@Param("id") Long id, @Param("errorMessage") String errorMessage, @Param("now") Instant now);

    /**
     * 요청한 지 오래됐는데 끝나지 않은 작업을 실패로 바꾼다. AI Worker의 종료 처리도 ANALYZING일 때만 반영되므로
     * 두 갱신이 겹쳐도 먼저 커밋한 쪽만 적용된다.
     */
    @Modifying
    @Query("""
            UPDATE AnalysisJob j
            SET j.status = com.bidradar.analysis.domain.AnalysisJobStatus.FAILED,
                j.errorMessage = :errorMessage,
                j.finishedAt = :now,
                j.updatedAt = :now
            WHERE j.status IN (com.bidradar.analysis.domain.AnalysisJobStatus.PENDING,
                               com.bidradar.analysis.domain.AnalysisJobStatus.ANALYZING)
              AND j.createdAt < :requestedBefore
            """)
    int failStale(@Param("requestedBefore") Instant requestedBefore,
                  @Param("errorMessage") String errorMessage,
                  @Param("now") Instant now);
}
