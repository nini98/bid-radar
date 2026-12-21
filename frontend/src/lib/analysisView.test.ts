import { describe, expect, it } from 'vitest';
import {
  getAnalysisView,
  isAnalysisConflict,
  markAnalysisRequested,
  shouldPollAnalysis,
} from './analysisView';
import type { ApiError } from './axios';
import type {
  AnalysisDetail,
  AnalysisDocument,
  AnalysisSourceFile,
  AnalysisJob,
  AnalysisJobStatus,
  BidAnalysisResult,
} from '../types/analysis';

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

function result(jobId: number, sourceFiles: AnalysisSourceFile[] = []): BidAnalysisResult {
  return {
    jobId,
    analyzedAt: '2026-12-19T06:01:00Z',
    report: {
      overview: { title: '제목', work: '하는 일', amount: null, period: null, awardMethod: null, participation: null },
      disqualifiers: [],
      evaluation: { technicalWeight: null, priceWeight: null, items: [] },
      schedule: [],
      documentGroups: [],
      documentsNote: null,
      burdens: [],
      questions: [],
      constructionDetails: [],
    },
    sourceFiles,
  };
}

function sourceFile(attachmentId: number, superseded: boolean, overrides: Partial<AnalysisSourceFile> = {}): AnalysisSourceFile {
  return { attachmentId, fileName: `첨부${attachmentId}.pdf`, superseded, read: true, isTruncated: false, ...overrides };
}

function detail(overrides: Partial<AnalysisDetail> = {}): AnalysisDetail {
  return { analyzable: true, latestJob: null, result: null, hasOutdatedResult: false, ...overrides };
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

describe('getAnalysisView - 변경공고 안내', () => {
  const previousFiles = [sourceFile(1, true), sourceFile(2, true)];

  it('결과를 만든 첨부가 이전 차수가 됐으면 다시 분석 안내를 보여준다', () => {
    const view = getAnalysisView(detail({ latestJob: job(1, 'COMPLETED'), result: result(1, previousFiles) }));
    expect(view.revisionNotice).toBe('REANALYZE');
  });

  it('바뀐 첨부 중 분석할 파일이 없으면 분석할 파일이 없다고 안내한다', () => {
    const view = getAnalysisView(
      detail({ analyzable: false, latestJob: job(1, 'COMPLETED'), result: result(1, previousFiles) }),
    );
    expect(view.revisionNotice).toBe('NOT_ANALYZABLE');
    expect(view.button).toBeNull();
  });

  it('이전 차수 첨부가 하나라도 있으면 안내한다', () => {
    const files = [sourceFile(1, false), sourceFile(2, true)];
    const view = getAnalysisView(detail({ latestJob: job(1, 'COMPLETED'), result: result(1, files) }));
    expect(view.revisionNotice).toBe('REANALYZE');
  });

  it('출처 첨부가 모두 현재 차수면 안내하지 않는다', () => {
    const files = [sourceFile(1, false)];
    const view = getAnalysisView(detail({ latestJob: job(1, 'COMPLETED'), result: result(1, files) }));
    expect(view.revisionNotice).toBeNull();
  });

  it('결과가 없으면 안내하지 않는다', () => {
    expect(getAnalysisView(detail()).revisionNotice).toBeNull();
    expect(getAnalysisView(detail({ latestJob: job(1, 'FAILED') })).revisionNotice).toBeNull();
  });

  it('다시 분석하는 중이거나 실패해 이전 결과를 보여줄 때도 안내를 유지한다', () => {
    const analyzing = getAnalysisView(detail({ latestJob: job(2, 'ANALYZING'), result: result(1, previousFiles) }));
    const failed = getAnalysisView(detail({ latestJob: job(2, 'FAILED'), result: result(1, previousFiles) }));
    expect(analyzing.revisionNotice).toBe('REANALYZE');
    expect(failed.revisionNotice).toBe('REANALYZE');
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

describe('getAnalysisView - 예전 방식 결과', () => {
  it('예전 방식 결과만 있으면 다시 분석을 안내하고, 확인 창 없는 버튼을 보여준다', () => {
    const documents = [doc({ status: 'FAILED', errorMessage: '첨부파일을 받지 못했습니다.' }), doc({ isTruncated: true })];
    const view = getAnalysisView(detail({ latestJob: job(1, 'PARTIAL', documents), hasOutdatedResult: true }));
    expect(view.showOutdated).toBe(true);
    expect(view.button).toBe('RETRY');
    expect(view.failedDocuments).toEqual([]);
    expect(view.truncatedFileNames).toEqual([]);
  });

  it('다시 분석하는 중이거나 실패하면 안내 대신 그 상태를 보여준다', () => {
    const analyzing = getAnalysisView(detail({ latestJob: job(2, 'ANALYZING'), hasOutdatedResult: true }));
    const failed = getAnalysisView(detail({ latestJob: job(2, 'FAILED'), hasOutdatedResult: true }));
    expect([analyzing.showOutdated, analyzing.phase, analyzing.button]).toEqual([false, 'IN_PROGRESS', null]);
    expect([failed.showOutdated, failed.phase, failed.button]).toEqual([false, 'FAILED', 'RETRY']);
  });
});

describe('getAnalysisView - 공고문을 읽지 못한 결과', () => {
  const unreadNotice = sourceFile(1, false, { fileName: '입찰공고문.pdf', read: false });

  it('결과를 만들 때 공고문을 읽지 못했으면 이전 결과여도 알린다', () => {
    const files = [sourceFile(2, false), unreadNotice];
    expect(getAnalysisView(detail({ latestJob: job(1, 'PARTIAL'), result: result(1, files) })).isNoticeUnread).toBe(true);
    expect(getAnalysisView(detail({ latestJob: job(2, 'FAILED'), result: result(1, files) })).isNoticeUnread).toBe(true);
  });

  it('공고문이 아닌 파일만 읽지 못했으면 알리지 않는다', () => {
    const files = [sourceFile(1, false, { fileName: '과업지시서.hwp', read: false }), sourceFile(2, false, { fileName: '공고문.pdf' })];
    expect(getAnalysisView(detail({ latestJob: job(1, 'PARTIAL'), result: result(1, files) })).isNoticeUnread).toBe(false);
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
