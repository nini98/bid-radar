import { useRef } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { fetchBidAnalysis, requestBidAnalysis } from '../api/analysis';
import { isAnalysisConflict, markAnalysisRequested, shouldPollAnalysis } from '../lib/analysisView';
import type { AnalysisDetail } from '../types/analysis';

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
    // 재조회 Promise를 반환해 끝날 때까지 pending을 유지한다. 그래야 "분석 중"이 보이기 전에 버튼이 다시 눌리지 않는다.
    onSuccess: (requested) => {
      const queryKey = bidAnalysisQueryKey(bidId);
      if (requested) {
        // 작업이 만들어졌으니 응답만으로 "분석 중"을 먼저 반영한다. 바로 뒤 재조회가 실패해도
        // 진행 중 상태라 주기적 확인이 이어지고, 다음 확인에서 실제 상태를 받는다.
        queryClient.setQueryData<AnalysisDetail>(queryKey, (old) => old && markAnalysisRequested(old, requested));
        return queryClient.invalidateQueries({ queryKey });
      }
      // 409는 작업 번호를 모르므로 재조회로만 상태를 알 수 있다. 재조회가 실패하면 요청 실패로 보여줘
      // 버튼을 다시 누를 수 있게 한다 (다시 누르면 또 409를 받고 재조회한다).
      return queryClient.invalidateQueries({ queryKey }, { throwOnError: true });
    },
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
