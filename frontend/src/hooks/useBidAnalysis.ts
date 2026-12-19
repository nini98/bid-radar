import { useRef } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { fetchBidAnalysis, requestBidAnalysis } from '../api/analysis';
import { isAnalysisConflict, shouldPollAnalysis } from '../lib/analysisView';

const POLL_INTERVAL_MS = 3000;

// 분석 결과는 공고 단위라 모든 사용자에게 같다 ("내 정보" 성격이 아니므로 사용자 id를 키에 넣지 않는다).
export function bidAnalysisQueryKey(bidId: number) {
  return ['bids', bidId, 'analysis'] as const;
}

export function useBidAnalysis(bidId: number) {
  return useQuery({
    queryKey: bidAnalysisQueryKey(bidId),
    queryFn: () => fetchBidAnalysis(bidId),
    // 진행 중일 때만 확인한다. 서버가 30분 뒤 멈춘 작업을 실패로 정리하므로 확인이 끝없이 이어지지 않는다.
    refetchInterval: (q) => (shouldPollAnalysis(q.state.data) ? POLL_INTERVAL_MS : false),
  });
}

export function useRequestBidAnalysis(bidId: number) {
  const queryClient = useQueryClient();
  // isPending은 리렌더 뒤에야 바뀌어 같은 tick의 연타를 못 막는다. ref로 즉시 잠근다 (useRetryMatchStatus와 같은 방식).
  const isRequestingRef = useRef(false);

  const mutation = useMutation({
    mutationFn: async () => {
      try {
        return await requestBidAnalysis(bidId);
      } catch (error) {
        // 이미 분석 중이거나 분석할 파일이 없으면 오류 대신 상태를 다시 불러와 그 상태를 보여준다.
        if (isAnalysisConflict(error)) return null;
        throw error;
      }
    },
    // 무효화 Promise를 반환해 재조회가 끝날 때까지 pending을 유지한다. 그래야 "분석 중"이 보이기 전에 버튼이 다시 눌리지 않는다.
    onSuccess: () => queryClient.invalidateQueries({ queryKey: bidAnalysisQueryKey(bidId) }),
    onSettled: () => {
      isRequestingRef.current = false;
    },
  });

  const request = () => {
    if (isRequestingRef.current) return;
    isRequestingRef.current = true;
    mutation.mutate();
  };

  return { ...mutation, mutate: request };
}
