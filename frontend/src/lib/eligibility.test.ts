import { describe, expect, it } from 'vitest';
import {
  eligibilityLabel,
  eligibilityStyle,
  eligibilityTypeLabel,
  needsProfileForEligibility,
} from './eligibility';
import type { EligibilityCheck } from '../types/bid';

function check(profileRequired: boolean): EligibilityCheck {
  return { type: 'REGION', status: 'NEEDS_CHECK', reason: '사유', profileRequired };
}

describe('참가 자격 표시', () => {
  it('판정마다 문구와 색이 다르다', () => {
    expect(eligibilityLabel('ELIGIBLE')).toBe('참가 가능');
    expect(eligibilityStyle('ELIGIBLE')).toContain('green');
    expect(eligibilityLabel('NEEDS_CHECK')).toBe('확인 필요');
    expect(eligibilityStyle('NEEDS_CHECK')).toContain('yellow');
    expect(eligibilityLabel('INELIGIBLE')).toBe('참가 불가');
    expect(eligibilityStyle('INELIGIBLE')).toContain('red');
  });

  it('조건 종류를 화면 이름으로 바꾼다', () => {
    expect(eligibilityTypeLabel('REGION')).toBe('참가 지역');
    expect(eligibilityTypeLabel('LICENSE')).toBe('업종(면허)');
  });

  it('확인 필요이고 프로필을 적지 않아 판정하지 못한 조건이 있으면 프로필 설정이 필요하다', () => {
    expect(needsProfileForEligibility('NEEDS_CHECK', [check(false), check(true)])).toBe(true);
    expect(needsProfileForEligibility('NEEDS_CHECK', [check(false)])).toBe(false);
    expect(needsProfileForEligibility('NEEDS_CHECK', [])).toBe(false);
  });

  it('이미 참가 불가면 프로필에 적지 않은 조건이 있어도 안내하지 않는다', () => {
    expect(needsProfileForEligibility('INELIGIBLE', [check(true)])).toBe(false);
  });
});
