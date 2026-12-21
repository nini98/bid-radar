import { describe, expect, it } from 'vitest';
import { getMatchBreakdown } from './matchBreakdown';
import type { RuleScore } from '../types/bid';

function rule(ruleName: string, score: number, maxScore: number, reason: string | null = '사유'): RuleScore {
  return { ruleName, score, maxScore, reason };
}

const ALL_RULES: RuleScore[] = [
  rule('techTagMatch', 0, 20),
  rule('businessAreaMatch', 0, 20),
  rule('budgetRange', 15, 15),
  rule('regionMatch', 10, 10),
  rule('industryRestriction', 10, 10),
  rule('bidType', 10, 10),
  rule('deadline', 10, 10),
  rule('regionRestriction', 5, 5),
];

describe('getMatchBreakdown', () => {
  it('규칙 이름을 항목 이름으로 바꾸고 계산 순서대로 점수/만점을 보여준다', () => {
    const breakdown = getMatchBreakdown(ALL_RULES, 60);

    expect(breakdown?.rows.map((row) => row.label)).toEqual([
      '기술 태그',
      '사업 분야',
      '예산 범위',
      '선호 지역',
      '업종(면허) 제한',
      '입찰·계약 방식',
      '마감 여유',
      '참가 지역 제한',
    ]);
    expect(breakdown?.rows[0].scoreText).toBe('0 / 20점');
    expect(breakdown?.rows[0].reason).toBe('사유');
  });

  it('만점 합이 100이면 환산 없이 획득 합 / 만점 합만 보여준다', () => {
    expect(getMatchBreakdown(ALL_RULES, 60)?.totalText).toBe('60 / 100점');
  });

  it('채점 제외가 없어도 만점 합이 85면 배지와 같은 100점 기준 환산이 붙는다', () => {
    const rules = [
      rule('techTagMatch', 20, 20),
      rule('businessAreaMatch', 20, 20),
      rule('budgetRange', 15, 15),
      rule('regionMatch', 10, 10),
      rule('bidType', 3, 10),
      rule('deadline', 0, 10),
    ];

    expect(getMatchBreakdown(rules, 80)?.totalText).toBe('68 / 85점 → 100점 기준 80점');
  });

  it('채점 제외 항목은 "채점 제외"로 보이고 합계에 100점 기준 환산(서버 총점)이 붙는다', () => {
    const rules = [rule('techTagMatch', 20, 20), rule('regionRestriction', 0, 0), rule('deadline', 5, 10)];

    const breakdown = getMatchBreakdown(rules, 83);

    expect(breakdown?.rows[1]).toMatchObject({ excluded: true, scoreText: '채점 제외' });
    expect(breakdown?.rows[0].excluded).toBe(false);
    expect(breakdown?.totalText).toBe('25 / 30점 → 100점 기준 83점');
  });

  it('모르는 규칙 이름은 그대로 보여주고 합계에 넣는다', () => {
    const breakdown = getMatchBreakdown([rule('techTagMatch', 20, 20), rule('newRule', 3, 5)], 88);

    expect(breakdown?.rows[1].label).toBe('newRule');
    expect(breakdown?.totalText).toBe('23 / 25점 → 100점 기준 88점');
  });

  it('항목 목록이 비면 null이라 사유 문장을 대신 보여준다', () => {
    expect(getMatchBreakdown([], 60)).toBeNull();
  });

  it('총점이 있으면 점수 없음이 아니다', () => {
    expect(getMatchBreakdown(ALL_RULES, 60)?.noScore).toBe(false);
  });

  it('채점할 조건이 없어 총점이 없으면 점수 없음으로 표시하고 항목은 모두 보여준다', () => {
    const rules = [
      rule('techTagMatch', 0, 0, '보유 기술 태그 미설정'),
      rule('budgetRange', 0, 0, '공고 예산 정보 없음'),
      rule('regionRestriction', 5, 5, '참가 가능 지역'),
    ];

    const breakdown = getMatchBreakdown(rules, null);

    expect(breakdown?.noScore).toBe(true);
    expect(breakdown?.rows.map((row) => row.scoreText)).toEqual(['채점 제외', '채점 제외', '5 / 5점']);
    expect(breakdown?.rows[1].reason).toBe('공고 예산 정보 없음');
  });
});
