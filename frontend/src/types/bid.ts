export type BidStatus = 'OPEN' | 'CLOSED' | 'CANCELED';
export type BidSortType = 'LATEST' | 'DEADLINE' | 'SCORE';
export type MatchGrade = 'STRONG_REVIEW' | 'RECOMMENDED' | 'NEED_REVIEW';
export type MatchResultStatus = 'SUCCESS' | 'FAILED';

export interface MatchResultSummary {
  status: MatchResultStatus;
  totalScore: number | null;
  grade: MatchGrade | null;
  displayText: string | null;
}

export interface MatchResult extends MatchResultSummary {
  scoreTech: number | null;
  scoreBusiness: number | null;
  scoreBudget: number | null;
  scoreRegion: number | null;
  matchedKeywords: string | null;
  scoreReason: string | null;
}

export interface BidNoticeSummary {
  id: number;
  title: string;
  agency: string | null;
  budget: number | null;
  region: string | null;
  bidType: string | null;
  status: BidStatus;
  bidDeadline: string | null;
  publishedAt: string | null;
  matchResult: MatchResultSummary | null;
}

export interface BidAttachment {
  id: number;
  fileName: string;
  fileType: string | null;
  fileSize: number | null;
  downloadUrl: string | null;
  isDownloaded: boolean;
  isAnalyzed: boolean;
}

export interface LicenseIndustry {
  code: string | null;
  name: string;
}

export interface RestrictedLicense {
  code: string | null;
  name: string;
  /** 면허 대신 인정하는 업종 */
  permittedIndustries: LicenseIndustry[];
  /** 주력분야 제한. 바깥 목록은 "또는", 안쪽 목록은 "모두 필요" */
  mainFields: string[][];
}

/** 면허제한 그룹. 그룹끼리는 "또는", 그룹 안의 면허는 "모두 필요" */
export interface LicenseGroup {
  groupNo: number;
  licenses: RestrictedLicense[];
}

export interface BidNoticeDetail {
  id: number;
  externalNoticeId: string;
  title: string;
  agency: string | null;
  budget: number | null;
  region: string | null;
  bidType: string | null;
  contractType: string | null;
  industryRestriction: string | null;
  regionRestriction: string | null;
  /** null은 정보를 받지 못함, 빈 목록은 제한 없음 */
  licenseRestrictions: LicenseGroup[] | null;
  qualificationSummary: string | null;
  noticeUrl: string | null;
  publishedAt: string | null;
  questionDeadline: string | null;
  documentDeadline: string | null;
  bidDeadline: string | null;
  openAt: string | null;
  status: BidStatus;
  collectedAt: string | null;
  attachments: BidAttachment[];
  matchResult: MatchResult | null;
}

export interface BidListSummary {
  todayNewCount: number;
  todayRecommendedCount: number;
  todayDeadlineCount: number;
}

export interface PageMeta {
  number: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface BidListResponse {
  summary: BidListSummary;
  content: BidNoticeSummary[];
  page: PageMeta;
}

export interface BidSearchParams {
  keyword?: string;
  region?: string;
  budgetMin?: number;
  budgetMax?: number;
  deadlineDays?: number;
  grade?: MatchGrade;
  sort?: BidSortType;
  page?: number;
  size?: number;
}
