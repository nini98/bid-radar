import type { EligibilityCheck, EligibilityStatus } from '../types/bid';

const STATUS_VIEW: Record<EligibilityStatus, { label: string; style: string }> = {
  ELIGIBLE: { label: '참가 가능', style: 'bg-green-50 text-green-600' },
  NEEDS_CHECK: { label: '확인 필요', style: 'bg-yellow-50 text-yellow-700' },
  INELIGIBLE: { label: '참가 불가', style: 'bg-red-50 text-red-500' },
};

const TYPE_LABELS: Record<EligibilityCheck['type'], string> = {
  REGION: '참가 지역',
  LICENSE: '업종(면허)',
};

export function eligibilityLabel(status: EligibilityStatus): string {
  return STATUS_VIEW[status].label;
}

export function eligibilityStyle(status: EligibilityStatus): string {
  return STATUS_VIEW[status].style;
}

export function eligibilityTypeLabel(type: EligibilityCheck['type']): string {
  return TYPE_LABELS[type] ?? type;
}

/**
 * 프로필 설정 링크를 붙일지. 최종 판정이 "확인 필요"이고 회사 프로필에 값을 적으면 판정할 수 있는 조건이 있을 때만이다.
 * 이미 참가 불가로 확정됐으면 프로필을 채워도 판정이 바뀌지 않으므로 안내하지 않는다.
 */
export function needsProfileForEligibility(status: EligibilityStatus, checks: EligibilityCheck[]): boolean {
  return status === 'NEEDS_CHECK' && checks.some((check) => check.profileRequired);
}
