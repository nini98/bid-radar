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

export interface AnalysisItem {
  text: string;
  /** 이 항목이 나온 첨부파일 (우선순위 순) */
  sourceAttachmentIds: number[];
}

export interface AnalysisSourceFile {
  attachmentId: number;
  fileName: string;
  /** 분석한 뒤 변경공고로 바뀌어 이전 차수가 된 첨부인지 */
  superseded: boolean;
}

export interface BidAnalysisResult {
  /** latestJob.jobId와 다르면 최근 요청은 실패했거나 진행 중이고, 이전 결과를 보여주는 중이다 */
  jobId: number;
  analyzedAt: string;
  summary: string;
  qualificationRequirements: AnalysisItem[];
  requiredDocuments: AnalysisItem[];
  risks: AnalysisItem[];
  checklist: AnalysisItem[];
  /** 이 결과를 만든 작업이 읽은 파일 (우선순위 순). 변경공고로 교체된 이전 차수 첨부도 담는다 */
  sourceFiles: AnalysisSourceFile[];
}

export interface AnalysisDetail {
  /** 분석할 수 있는 첨부파일(PDF·HWP·HWPX)이 있는지 */
  analyzable: boolean;
  /** 가장 최근 분석 요청. 한 번도 요청하지 않았으면 null */
  latestJob: AnalysisJob | null;
  /** 가장 최근 성공 결과. 없으면 null */
  result: BidAnalysisResult | null;
}

export interface AnalysisRequestResult {
  jobId: number;
  status: AnalysisJobStatus;
}
