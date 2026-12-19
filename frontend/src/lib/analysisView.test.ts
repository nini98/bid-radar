import { describe, expect, it } from 'vitest';
import {
  getAnalysisView,
  isAnalysisConflict,
  markAnalysisRequested,
  resolveSourceFileNames,
  shouldPollAnalysis,
} from './analysisView';
import type { ApiError } from './axios';
import type {
  AnalysisDetail,
  AnalysisDocument,
  AnalysisJob,
  AnalysisJobStatus,
  BidAnalysisResult,
} from '../types/analysis';
import type { BidAttachment } from '../types/bid';

function doc(overrides: Partial<AnalysisDocument> = {}): AnalysisDocument {
  return { attachmentId: 1, fileName: '공고서.pdf', status: 'SUCCESS', errorMessage: null, isTruncated: false, ...overrides };
}

function job(jobId: number, status: AnalysisJobStatus, documents: AnalysisDocument[] = [doc()]): AnalysisJob {
  return {
    jobId,
    status,
    errorMessage: status === 'FAILED' ? '분석 서버에 연결하지 못했습니다.' : null,
    requestedAt: '2026-12-19T06:00:00Z',
    finishedAt: null,
    documents,
  };
}

function result(jobId: number): BidAnalysisResult {
  return {
    jobId,
    analyzedAt: '2026-12-19T06:01:00Z',
    summary: '요약',
    qualificationRequirements: [],
    requiredDocuments: [],
    risks: [],
    checklist: [],
  };
}

function detail(overrides: Partial<AnalysisDetail> = {}): AnalysisDetail {
  return { analyzable: true, latestJob: null, result: null, ...overrides };
}

describe('getAnalysisView - 상태 구분', () => {
  it('분석한 적 없으면 NONE이고 시작 버튼을 보여준다', () => {
    const view = getAnalysisView(detail());
    expect(view.phase).toBe('NONE');
    expect(view.button).toBe('START');
    expect(view.showNotAnalyzable).toBe(false);
  });

  it('분석할 첨부파일이 없으면 버튼 없이 안내를 보여준다', () => {
    const view = getAnalysisView(detail({ analyzable: false }));
    expect(view.button).toBeNull();
    expect(view.showNotAnalyzable).toBe(true);
  });

  it.each<AnalysisJobStatus>(['PENDING', 'ANALYZING'])('%s면 진행 중이고 버튼을 보여주지 않는다', (status) => {
    const view = getAnalysisView(detail({ latestJob: job(1, status) }));
    expect(view.phase).toBe('IN_PROGRESS');
    expect(view.button).toBeNull();
  });

  it.each<AnalysisJobStatus>(['COMPLETED', 'PARTIAL'])('%s면 완료이고 확인 창이 있는 다시 분석 버튼을 보여준다', (status) => {
    const view = getAnalysisView(detail({ latestJob: job(1, status), result: result(1) }));
    expect(view.phase).toBe('DONE');
    expect(view.button).toBe('REANALYZE');
    expect(view.isPreviousResult).toBe(false);
  });

  it('처음 분석이 실패하면 확인 창 없는 다시 분석 버튼을 보여준다', () => {
    const view = getAnalysisView(detail({ latestJob: job(1, 'FAILED') }));
    expect(view.phase).toBe('FAILED');
    expect(view.button).toBe('RETRY');
    expect(view.result).toBeNull();
  });
});

describe('getAnalysisView - 이전 결과', () => {
  it('최근 분석이 실패해도 이전 결과를 이전 결과로 보여주고, 다시 분석은 확인 창 없이 한다', () => {
    const view = getAnalysisView(detail({ latestJob: job(2, 'FAILED'), result: result(1) }));
    expect(view.result?.jobId).toBe(1);
    expect(view.isPreviousResult).toBe(true);
    expect(view.button).toBe('RETRY');
  });

  it('다시 분석하는 중에도 이전 결과를 이전 결과로 보여준다', () => {
    const view = getAnalysisView(detail({ latestJob: job(2, 'ANALYZING'), result: result(1) }));
    expect(view.phase).toBe('IN_PROGRESS');
    expect(view.result?.jobId).toBe(1);
    expect(view.isPreviousResult).toBe(true);
  });

  it('분석할 파일이 없어져도 남아 있는 결과는 보여주고 버튼은 숨긴다', () => {
    const view = getAnalysisView(detail({ analyzable: false, latestJob: job(1, 'COMPLETED'), result: result(1) }));
    expect(view.result?.jobId).toBe(1);
    expect(view.button).toBeNull();
  });
});

describe('getAnalysisView - 파일별 안내', () => {
  it('실패한 파일과 그 이유만 모은다', () => {
    const view = getAnalysisView(
      detail({
        latestJob: job(1, 'PARTIAL', [
          doc({ attachmentId: 1, fileName: '공고서.pdf' }),
          doc({ attachmentId: 2, fileName: '과업지시서.hwp', status: 'FAILED', errorMessage: '첨부파일을 받지 못했습니다.' }),
        ]),
        result: result(1),
      }),
    );
    expect(view.failedDocuments).toEqual([{ attachmentId: 2, fileName: '과업지시서.hwp', errorMessage: '첨부파일을 받지 못했습니다.' }]);
  });

  it('앞부분만 분석한 파일만 모으고, 아직 분석 전(null)인 파일은 넣지 않는다', () => {
    const view = getAnalysisView(
      detail({
        latestJob: job(1, 'COMPLETED', [
          doc({ attachmentId: 1, fileName: '제안요청서.hwp', isTruncated: true }),
          doc({ attachmentId: 2, fileName: '공고서.pdf', isTruncated: false }),
          doc({ attachmentId: 3, fileName: '서식.hwpx', status: null, isTruncated: null }),
        ]),
        result: result(1),
      }),
    );
    expect(view.truncatedFileNames).toEqual(['제안요청서.hwp']);
  });
});

describe('shouldPollAnalysis', () => {
  it.each<AnalysisJobStatus>(['PENDING', 'ANALYZING'])('%s면 상태를 다시 확인한다', (status) => {
    expect(shouldPollAnalysis(detail({ latestJob: job(1, status) }))).toBe(true);
  });

  it.each<AnalysisJobStatus>(['COMPLETED', 'PARTIAL', 'FAILED'])('%s면 확인을 멈춘다', (status) => {
    expect(shouldPollAnalysis(detail({ latestJob: job(1, status) }))).toBe(false);
  });

  it('분석한 적 없거나 아직 불러오지 않았으면 확인하지 않는다', () => {
    expect(shouldPollAnalysis(detail())).toBe(false);
    expect(shouldPollAnalysis(undefined)).toBe(false);
  });
});

describe('resolveSourceFileNames', () => {
  const attachments: BidAttachment[] = [
    { id: 10, fileName: '공고서.pdf', fileType: 'pdf', fileSize: null, downloadUrl: null, isDownloaded: true, isAnalyzed: false },
    { id: 11, fileName: '제안요청서.hwp', fileType: 'hwp', fileSize: null, downloadUrl: null, isDownloaded: true, isAnalyzed: false },
  ];

  it('출처 번호를 순서대로 파일 이름으로 바꾼다', () => {
    expect(resolveSourceFileNames([11, 10], attachments)).toEqual(['제안요청서.hwp', '공고서.pdf']);
  });

  it('첨부파일 목록에 없는 번호는 뺀다', () => {
    expect(resolveSourceFileNames([99, 10], attachments)).toEqual(['공고서.pdf']);
  });
});

describe('isAnalysisConflict', () => {
  function apiError(resultCode: string | null): ApiError {
    const err = new Error('메시지') as ApiError;
    err.resultCode = resultCode;
    return err;
  }

  it('409면 true', () => {
    expect(isAnalysisConflict(apiError('409'))).toBe(true);
  });

  it('그 밖의 오류는 false', () => {
    expect(isAnalysisConflict(apiError('500'))).toBe(false);
    expect(isAnalysisConflict(apiError(null))).toBe(false);
    expect(isAnalysisConflict(new Error('네트워크 오류'))).toBe(false);
  });
});

describe('markAnalysisRequested', () => {
  it('요청한 작업을 진행 중으로 반영하고, 이전 결과는 이전 결과로 남긴다', () => {
    const marked = markAnalysisRequested(detail({ latestJob: job(1, 'FAILED'), result: result(1) }), { jobId: 2, status: 'PENDING' });
    const view = getAnalysisView(marked);
    expect(view.phase).toBe('IN_PROGRESS');
    expect(view.latestJob?.jobId).toBe(2);
    expect(view.isPreviousResult).toBe(true);
    expect(shouldPollAnalysis(marked)).toBe(true);
  });
});
