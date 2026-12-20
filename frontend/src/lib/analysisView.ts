import type { ApiError } from './axios';
import type { AnalysisDetail, AnalysisJob, AnalysisRequestResult, BidAnalysisResult } from '../types/analysis';
import type { BidAttachment } from '../types/bid';

/**
 * 분석 영역이 무엇을 보여줄지.
 * - NONE: 분석한 적 없음
 * - IN_PROGRESS: 최근 요청이 대기·분석 중
 * - DONE: 최근 요청이 성공(일부 성공 포함)
 * - FAILED: 최근 요청이 실패
 */
export type AnalysisPhase = 'NONE' | 'IN_PROGRESS' | 'DONE' | 'FAILED';

/**
 * - START: 결과가 없을 때의 "AI 분석 시작"
 * - RETRY: 최근 요청이 실패했을 때의 "다시 분석" (확인 창 없음)
 * - REANALYZE: 최근 결과가 있을 때의 "다시 분석" (비용이 드니 확인 창을 띄운다)
 */
export type AnalysisButton = 'START' | 'RETRY' | 'REANALYZE';

export interface FailedDocument {
  attachmentId: number;
  fileName: string;
  errorMessage: string | null;
}

export interface AnalysisView {
  phase: AnalysisPhase;
  /** null이면 버튼을 보여주지 않는다 (진행 중이거나 분석할 파일이 없음) */
  button: AnalysisButton | null;
  /** 분석할 수 있는 첨부파일이 없다는 안내를 보여줄지 */
  showNotAnalyzable: boolean;
  latestJob: AnalysisJob | null;
  result: BidAnalysisResult | null;
  /** 보여주는 결과가 최근 요청이 아닌 이전 요청의 결과인지 */
  isPreviousResult: boolean;
  /** 최근 요청에서 실패한 파일. 일부 성공과 실패 안내에 쓴다 */
  failedDocuments: FailedDocument[];
  /** 최근 요청에서 앞부분만 분석한 파일 이름 */
  truncatedFileNames: string[];
}

const ACTIVE_STATUSES = new Set(['PENDING', 'ANALYZING']);

function toPhase(job: AnalysisJob | null): AnalysisPhase {
  if (!job) return 'NONE';
  if (ACTIVE_STATUSES.has(job.status)) return 'IN_PROGRESS';
  if (job.status === 'FAILED') return 'FAILED';
  return 'DONE';
}

function toButton(phase: AnalysisPhase, analyzable: boolean, hasResult: boolean): AnalysisButton | null {
  if (!analyzable || phase === 'IN_PROGRESS') return null;
  if (phase === 'FAILED') return 'RETRY';
  return hasResult ? 'REANALYZE' : 'START';
}

export function getAnalysisView(detail: AnalysisDetail): AnalysisView {
  const { analyzable, latestJob, result } = detail;
  const phase = toPhase(latestJob);
  const documents = latestJob?.documents ?? [];

  return {
    phase,
    button: toButton(phase, analyzable, result !== null),
    showNotAnalyzable: !analyzable,
    latestJob,
    result,
    isPreviousResult: result !== null && latestJob !== null && result.jobId !== latestJob.jobId,
    failedDocuments: documents
      .filter((doc) => doc.status === 'FAILED')
      .map((doc) => ({ attachmentId: doc.attachmentId, fileName: doc.fileName, errorMessage: doc.errorMessage })),
    truncatedFileNames: documents.filter((doc) => doc.isTruncated === true).map((doc) => doc.fileName),
  };
}

/** 대기·분석 중일 때만 상태를 다시 확인한다. 끝났거나 분석한 적 없으면 확인하지 않는다 */
export function shouldPollAnalysis(detail: AnalysisDetail | undefined): boolean {
  return !!detail?.latestJob && ACTIVE_STATUSES.has(detail.latestJob.status);
}

export type SourceFile = Pick<BidAttachment, 'id' | 'fileName'>;

/**
 * 출처 이름을 찾을 파일 목록. 상세의 첨부 목록은 현재 차수 첨부만 담으므로, 변경공고 전에 분석한 결과의 출처는
 * 분석 작업이 읽은 파일 목록에서 찾는다.
 */
export function sourceFilesOf(attachments: BidAttachment[], job: AnalysisJob | null): SourceFile[] {
  const files: SourceFile[] = attachments.map(({ id, fileName }) => ({ id, fileName }));
  const ids = new Set(files.map((file) => file.id));
  for (const document of job?.documents ?? []) {
    if (ids.has(document.attachmentId)) continue;
    files.push({ id: document.attachmentId, fileName: document.fileName });
    ids.add(document.attachmentId);
  }
  return files;
}

/** 항목의 출처 첨부파일 번호를 파일 이름으로 바꾼다. 파일 목록에 없는 번호는 뺀다 */
export function resolveSourceFileNames(sourceAttachmentIds: number[], attachments: SourceFile[]): string[] {
  const nameById = new Map(attachments.map((file) => [file.id, file.fileName]));
  return sourceAttachmentIds.flatMap((id) => {
    const name = nameById.get(id);
    return name ? [name] : [];
  });
}

/**
 * 분석 요청이 409로 거절됐는지. 409는 "이미 분석 중"이거나 "분석할 첨부파일이 없음"인데,
 * 둘 다 오류로 띄우지 않고 상태를 다시 불러오면 화면이 그 상태(분석 중 / 분석 불가 안내)를 보여준다.
 */
export function isAnalysisConflict(error: unknown): boolean {
  return error instanceof Error && (error as ApiError).resultCode === '409';
}

/**
 * 분석 요청이 받아들여졌을 때, 재조회 전에 화면 상태를 "분석 중"으로 바꾼다.
 * 이전 결과는 그대로 두므로 "이전 분석 결과"로 계속 보인다. 대상 파일은 재조회로 채워진다.
 */
export function markAnalysisRequested(detail: AnalysisDetail, requested: AnalysisRequestResult): AnalysisDetail {
  return {
    ...detail,
    latestJob: {
      jobId: requested.jobId,
      status: requested.status,
      errorMessage: null,
      requestedAt: new Date().toISOString(),
      finishedAt: null,
      documents: [],
    },
  };
}
