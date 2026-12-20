package com.bidradar.match.repository;

import com.bidradar.match.domain.BidMatchResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BidMatchResultRepository extends JpaRepository<BidMatchResult, Long> {

    Optional<BidMatchResult> findByBidNoticeIdAndCompanyId(Long bidNoticeId, Long companyId);

    /** 주어진 채점 규칙 버전보다 낮은 버전으로 계산된 결과가 하나라도 있는 회사 (Issue #92) */
    @Query("SELECT DISTINCT r.company.id FROM BidMatchResult r WHERE r.ruleVersion < :version ORDER BY r.company.id")
    List<Long> findCompanyIdsWithRuleVersionBelow(@Param("version") int version);

    /**
     * 공고×회사 조합 단위로 트랜잭션이 끝날 때까지 잠근다 (PostgreSQL advisory lock, Issue #53).
     * 같은 조합을 계산하는 다른 트랜잭션은 여기서 기다린다. 키가 겹쳐도 잠깐 더 기다릴 뿐 결과는 틀리지 않는다.
     * {@code pg_advisory_xact_lock}은 void를 돌려줘 바로 매핑할 수 없어 감싼 행 수를 돌려준다.
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(:bidKey, :companyKey)) AS locked",
            nativeQuery = true)
    long lockPair(@Param("bidKey") int bidKey, @Param("companyKey") int companyKey);
}
