import { describe, expect, it } from 'vitest';
import { formatBudget, formatDate, formatDateTime, formatInstant } from './format';

describe('formatBudget', () => {
  it('1억 이상이면 억 단위로 표시한다', () => {
    expect(formatBudget(150_000_000)).toBe('1.5억');
  });

  it('1만 이상 1억 미만이면 만 단위로 표시한다', () => {
    expect(formatBudget(50_000)).toBe('5만');
  });

  it('1만 미만이면 원 단위 그대로 표시한다', () => {
    expect(formatBudget(5000)).toBe('5,000원');
  });
});

describe('formatDate', () => {
  it('ISO 문자열에서 날짜 부분만 추출한다', () => {
    expect(formatDate('2026-07-20T10:30:00')).toBe('2026-07-20');
  });
});

describe('formatDateTime', () => {
  it('ISO 문자열에서 날짜와 시:분을 추출한다', () => {
    expect(formatDateTime('2026-07-20T10:30:00')).toBe('2026-07-20 10:30');
  });
});

describe('formatInstant', () => {
  it('UTC Instant를 지정한 시간대의 날짜와 시:분으로 바꾼다', () => {
    expect(formatInstant('2026-12-19T06:05:30.123Z', 'Asia/Seoul')).toBe('2026-12-19 15:05');
  });

  it('시간대 변환으로 날짜가 바뀌는 경우도 반영한다', () => {
    expect(formatInstant('2026-12-19T15:30:00Z', 'Asia/Seoul')).toBe('2026-12-20 00:30');
  });
});
