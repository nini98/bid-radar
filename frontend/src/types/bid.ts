export type BidStatus = 'OPEN' | 'CLOSED' | 'CANCELED';
export type BidSortType = 'LATEST' | 'DEADLINE' | 'SCORE';
export type MatchGrade = 'STRONG_REVIEW' | 'RECOMMENDED' | 'NEED_REVIEW';
export type MatchResultStatus = 'SUCCESS' | 'FAILED';

/** 참가 자격 판정. 확실할 때만 가능·불가이고 모르면 확인 필요 */
export type EligibilityStatus = 'ELIGIBLE' | 'NEEDS_CHECK' | 'INELIGIBLE';
/** 목록의 참가 자격 필터. 보내지 않으면 전체 */
export type EligibilityFilter = 'ELIGIBLE_ONLY' | 'EXCLUDE_INELIGIBLE';

export interface MatchResultSummary {
  status: MatchResultStatus;
  totalScore: number | null;
  grade: MatchGrade | null;
  displayText: string | null;
  /** 참가 자격 최종 판정. 계산 실패이거나 아직 다시 계산되지 않은 결과면 null */
  eligibility: EligibilityStatus | null;
}

/** 지역·면허별 참가 자격 판정 */
export interface EligibilityCheck {
  type: 'REGION' | 'LICENSE';
  status: EligibilityStatus;
  reason: string;
  /** 회사 프로필에 값을 적지 않아 판정하지 못했는지 */
  profileRequired: boolean;
}

/** 적합도 채점 항목 하나. maxScore가 0이면 정보를 받지 못해 채점에서 빠진 항목이다 */
export interface RuleScore {
  ruleName: string;
  score: number;
  maxScore: number;
  reason: string | null;
}

export interface MatchResult extends MatchResultSummary {
  scoreTech: number | null;
  scoreBusiness: number | null;
  scoreBudget: number | null;
  scoreRegion: number | null;
  matchedKeywords: string | null;
  scoreReason: string | null;
  /** 채점 항목별 결과 (계산 순서). 계산 실패이거나 읽을 수 없으면 빈 목록 */
  ruleScores: RuleScore[];
  eligibilityChecks: EligibilityCheck[];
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
  eligibility?: EligibilityFilter;
  sort?: BidSortType;
  page?: number;
  size?: number;
}
