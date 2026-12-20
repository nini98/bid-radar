package com.bidradar.bid.event;

import java.time.LocalDate;
import java.util.List;

/**
 * 한 날짜의 공고 저장이 모두 끝난 뒤 한 번 발행한다. 수집 스레드에서 동기로 처리된다.
 *
 * @param externalNoticeIds 저장했거나 적합도에 쓰는 값이 바뀐 공고의 공고번호. 취소된 공고도 들어 있을 수 있다
 */
public record BidNoticesCollectedEvent(LocalDate date, List<String> externalNoticeIds) {
}
