import { describe, expect, it, vi, beforeEach } from 'vitest';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderHook, waitFor, act } from '@testing-library/react';
import type { ReactNode } from 'react';
import { useBidAnalysis, useRequestBidAnalysis } from './useBidAnalysis';
import * as analysisApi from '../api/analysis';
import type { ApiError } from '../lib/axios';
import type { AnalysisDetail } from '../types/analysis';

vi.mock('../api/analysis');

function apiError(resultCode: string, message: string): ApiError {
  const err = new Error(message) as ApiError;
  err.resultCode = resultCode;
  return err;
}

const inProgress: AnalysisDetail = {
  analyzable: true,
  latestJob: {
    jobId: 7,
    status: 'PENDING',
    errorMessage: null,
    requestedAt: '2026-12-19T06:00:00Z',
    finishedAt: null,
    documents: [],
  },
  result: null,
  hasOutdatedResult: false,
};

function setup() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  );
  const view = renderHook(() => ({ query: useBidAnalysis(1), request: useRequestBidAnalysis(1) }), { wrapper });
  return view;
}

describe('useRequestBidAnalysis', () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it('이미 분석 중(409)이면 오류로 띄우지 않고 상태를 다시 불러와 분석 중을 보여준다', async () => {
    vi.mocked(analysisApi.fetchBidAnalysis)
      .mockResolvedValueOnce({ analyzable: true, latestJob: null, result: null, hasOutdatedResult: false })
      .mockResolvedValue(inProgress);
    vi.mocked(analysisApi.requestBidAnalysis).mockRejectedValue(apiError('409', '이미 분석 중입니다.'));

    const { result } = setup();
    await waitFor(() => expect(result.current.query.data?.latestJob).toBeNull());

    act(() => result.current.request.mutate());

    await waitFor(() => expect(result.current.query.data?.latestJob?.status).toBe('PENDING'));
    await waitFor(() => expect(result.current.request.isPending).toBe(false));
    expect(result.current.request.isError).toBe(false);
  });

  it('409가 아닌 실패는 오류 메시지로 보여준다', async () => {
    vi.mocked(analysisApi.fetchBidAnalysis).mockResolvedValue({ analyzable: true, latestJob: null, result: null, hasOutdatedResult: false });
    vi.mocked(analysisApi.requestBidAnalysis).mockRejectedValue(apiError('500', '서버 오류가 발생했습니다.'));

    const { result } = setup();
    await waitFor(() => expect(result.current.query.isSuccess).toBe(true));

    act(() => result.current.request.mutate());

    await waitFor(() => expect(result.current.request.isError).toBe(true));
    expect(result.current.request.error?.message).toBe('서버 오류가 발생했습니다.');
  });

  // Codex 리뷰(PR #73): 요청 직후 재조회가 실패해도 "분석 중"과 주기적 확인이 유지돼야 결과가 나중에 나타난다
  it('요청이 받아들여진 뒤 재조회가 실패해도 진행 중으로 보이고 상태 확인을 이어간다', async () => {
    vi.mocked(analysisApi.fetchBidAnalysis)
      .mockResolvedValueOnce({ analyzable: true, latestJob: null, result: null, hasOutdatedResult: false })
      .mockRejectedValueOnce(apiError('500', '서버 오류가 발생했습니다.'))
      .mockResolvedValue(inProgress);
    vi.mocked(analysisApi.requestBidAnalysis).mockResolvedValue({ jobId: 7, status: 'PENDING' });

    const { result } = setup();
    await waitFor(() => expect(result.current.query.isSuccess).toBe(true));

    act(() => result.current.request.mutate());

    await waitFor(() => expect(result.current.request.isSuccess).toBe(true));
    expect(result.current.query.data?.latestJob).toMatchObject({ jobId: 7, status: 'PENDING' });
    // 재조회는 실패했지만 진행 중이라 다음 확인(3초 뒤)에서 실제 상태를 받는다
    await waitFor(() => expect(analysisApi.fetchBidAnalysis).toHaveBeenCalledTimes(3), { timeout: 5000 });
  });

  it('409 뒤 재조회까지 실패하면 요청 실패로 보여줘 다시 누를 수 있게 한다', async () => {
    vi.mocked(analysisApi.fetchBidAnalysis)
      .mockResolvedValueOnce({ analyzable: true, latestJob: null, result: null, hasOutdatedResult: false })
      .mockRejectedValue(apiError('500', '서버 오류가 발생했습니다.'));
    vi.mocked(analysisApi.requestBidAnalysis).mockRejectedValue(apiError('409', '이미 분석 중입니다.'));

    const { result } = setup();
    await waitFor(() => expect(result.current.query.isSuccess).toBe(true));

    act(() => result.current.request.mutate());

    await waitFor(() => expect(result.current.request.isError).toBe(true));
    expect(result.current.request.error?.message).toBe('서버 오류가 발생했습니다.');
  });

  it('연달아 눌러도 요청은 한 번만 보낸다', async () => {
    vi.mocked(analysisApi.fetchBidAnalysis).mockResolvedValue({ analyzable: true, latestJob: null, result: null, hasOutdatedResult: false });
    vi.mocked(analysisApi.requestBidAnalysis).mockResolvedValue({ jobId: 7, status: 'PENDING' });

    const { result } = setup();
    await waitFor(() => expect(result.current.query.isSuccess).toBe(true));

    act(() => {
      result.current.request.mutate();
      result.current.request.mutate();
    });

    await waitFor(() => expect(result.current.request.isSuccess).toBe(true));
    expect(analysisApi.requestBidAnalysis).toHaveBeenCalledTimes(1);
  });
});
