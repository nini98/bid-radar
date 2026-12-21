import type { RuleScore } from '../types/bid';

// industryRestriction·regionRestriction은 참가 자격으로 분리됐지만(Issue #92), 재계산 전 결과에는 남아 있어 이름을 둔다
const RULE_LABELS: Record<string, string> = {
  techTagMatch: '기술 태그',
  businessAreaMatch: '사업 분야',
  budgetRange: '예산 범위',
  regionMatch: '선호 지역',
  industryRestriction: '업종(면허) 제한',
  bidType: '입찰·계약 방식',
  deadline: '마감 여유',
  regionRestriction: '참가 지역 제한',
};

export interface BreakdownRow {
  ruleName: string;
  /** 표시 이름. 모르는 규칙은 내부 이름 그대로 */
  label: string;
  reason: string | null;
  /** 회사가 그 조건을 적지 않았거나 공고에 정보가 없어 채점에서 빠졌는지 (만점 0) */
  excluded: boolean;
  /** "0 / 20점" 또는 "채점 제외" */
  scoreText: string;
}

export interface MatchBreakdown {
  rows: BreakdownRow[];
  /** "68 / 85점 → 100점 기준 80점". 만점 합이 100이면 환산 없이 "60 / 100점" */
  totalText: string;
  /** 채점할 조건이 없어 총점이 없는지. 화면은 합계 대신 프로필 등록 안내를 보여준다 (Issue #92) */
  noScore: boolean;
}

/**
 * 적합도 항목별 점수와 합계 문구를 만든다. 총점은 서버 값을 그대로 써서 배지와 같게 한다.
 * 항목 목록이 비면 null — 화면은 사유 문장을 대신 보여준다.
 */
export function getMatchBreakdown(ruleScores: RuleScore[], totalScore: number | null): MatchBreakdown | null {
  if (ruleScores.length === 0) return null;

  const rows = ruleScores.map((rule) => {
    const excluded = rule.maxScore === 0;
    return {
      ruleName: rule.ruleName,
      label: RULE_LABELS[rule.ruleName] ?? rule.ruleName,
      reason: rule.reason,
      excluded,
      scoreText: excluded ? '채점 제외' : `${rule.score} / ${rule.maxScore}점`,
    };
  });

  const earned = ruleScores.reduce((sum, rule) => sum + rule.score, 0);
  const max = ruleScores.reduce((sum, rule) => sum + rule.maxScore, 0);
  const sumText = `${earned} / ${max}점`;
  const totalText = max !== 100 && totalScore !== null ? `${sumText} → 100점 기준 ${totalScore}점` : sumText;

  return { rows, totalText, noScore: totalScore === null };
}
