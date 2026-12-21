import type { MatchResultSummary } from '../types/bid';

/** 계산은 성공했지만 회사가 적은 조건 중 채점할 것이 없어 총점이 없는 결과 (Issue #92) */
export function isNoScore(matchResult: MatchResultSummary | null): boolean {
  return matchResult !== null && matchResult.status === 'SUCCESS' && matchResult.totalScore === null;
}

export function matchBadgeStyle(matchResult: MatchResultSummary | null): string {
  if (!matchResult) return 'bg-gray-50 text-gray-400';
  if (matchResult.status === 'FAILED') return 'bg-red-50 text-red-500';
  if (matchResult.totalScore !== null && matchResult.totalScore >= 80) return 'bg-green-50 text-green-600';
  if (matchResult.totalScore !== null && matchResult.totalScore >= 60) return 'bg-orange-50 text-orange-500';
  return 'bg-gray-50 text-gray-400';
}

export function matchBadgeLabel(matchResult: MatchResultSummary | null): string {
  if (!matchResult) return '미설정';
  if (matchResult.status === 'FAILED') return '계산 실패';
  if (isNoScore(matchResult)) return '점수 없음';
  return `${matchResult.displayText} ${matchResult.totalScore}점`;
}
