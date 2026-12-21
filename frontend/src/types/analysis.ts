// 백엔드 com.bidradar.analysis.dto.response 대응

export type AnalysisJobStatus = 'PENDING' | 'ANALYZING' | 'COMPLETED' | 'PARTIAL' | 'FAILED';
export type DocumentAnalysisStatus = 'SUCCESS' | 'FAILED';

export interface AnalysisDocument {
  attachmentId: number;
  fileName: string;
  /** 이 파일의 분석이 끝나기 전에는 null */
  status: DocumentAnalysisStatus | null;
  errorMessage: string | null;
  /** 이 파일의 분석이 끝나기 전에는 null */
  isTruncated: boolean | null;
}

export interface AnalysisJob {
  jobId: number;
  status: AnalysisJobStatus;
  errorMessage: string | null;
  requestedAt: string;
  finishedAt: string | null;
  /** 이번 작업이 분석하는 파일 (우선순위 순) */
  documents: AnalysisDocument[];
}

/** 결과를 만든 작업의 대상 파일 */
export interface AnalysisSourceFile {
  attachmentId: number;
  fileName: string;
  /** 분석한 뒤 변경공고로 바뀌어 이전 차수가 된 첨부인지 */
  superseded: boolean;
  /** 이 파일을 읽어 결과에 반영했는지 */
  read: boolean;
  /** 문서가 길어 앞부분만 읽었는지 */
  isTruncated: boolean;
}

export interface AnalysisOverview {
  title: string;
  work: string;
  /** 아래 네 값은 문서에 없으면 null */
  amount: string | null;
  period: string | null;
  awardMethod: string | null;
  participation: string | null;
}

export interface AnalysisReportItem {
  title: string;
  /** 덧붙일 내용이 없으면 빈 문자열 */
  detail: string;
  sourceAttachmentIds: number[];
}

export interface AnalysisScheduleItem extends AnalysisReportItem {
  /** "1/7 18:00", "계약 후 30일 이내"처럼 문서에 적힌 시점 */
  when: string;
}

export interface AnalysisDocumentGroup {
  stage: string;
  documents: string[];
  sourceAttachmentIds: number[];
}

/** 공고 하나를 입찰 검토 순서로 정리한 결과. 문서에서 찾지 못한 목록은 비어 있다 */
export interface AnalysisReport {
  overview: AnalysisOverview;
  disqualifiers: AnalysisReportItem[];
  evaluation: {
    technicalWeight: number | null;
    priceWeight: number | null;
    items: AnalysisReportItem[];
  };
  schedule: AnalysisScheduleItem[];
  documentGroups: AnalysisDocumentGroup[];
  documentsNote: string | null;
  burdens: AnalysisReportItem[];
  questions: AnalysisReportItem[];
  constructionDetails: AnalysisReportItem[];
}

export interface BidAnalysisResult {
  /** latestJob.jobId와 다르면 최근 요청은 실패했거나 진행 중이고, 이전 결과를 보여주는 중이다 */
  jobId: number;
  analyzedAt: string;
  report: AnalysisReport;
  /** 우선순위 순. 읽지 못한 파일과 변경공고로 교체된 이전 차수 첨부도 담는다 */
  sourceFiles: AnalysisSourceFile[];
}

export interface AnalysisDetail {
  /** 분석할 수 있는 첨부파일(PDF·HWP·HWPX)이 있는지 */
  analyzable: boolean;
  /** 가장 최근 분석 요청. 한 번도 요청하지 않았으면 null */
  latestJob: AnalysisJob | null;
  /** 가장 최근 성공 결과. 없으면 null */
  result: BidAnalysisResult | null;
  /** 예전 방식 결과만 있어 다시 분석해야 하는지. true면 result는 null */
  hasOutdatedResult: boolean;
}

export interface AnalysisRequestResult {
  jobId: number;
  status: AnalysisJobStatus;
}
