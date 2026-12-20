import { describe, expect, it } from 'vitest';
import { formatRegionRestriction, regionOptions } from './region';

describe('formatRegionRestriction', () => {
  it('정보를 받지 못했으면(null) "-"', () => {
    expect(formatRegionRestriction(null)).toBe('-');
  });

  it('제한이 없으면(빈 문자열) "없음"', () => {
    expect(formatRegionRestriction('')).toBe('없음');
  });

  it('3곳까지는 모두 보여준다', () => {
    expect(formatRegionRestriction('부산광역시, 울산광역시, 경상남도')).toBe('부산광역시, 울산광역시, 경상남도');
  });

  it('4곳 이상이면 첫 지역 외 N곳으로 줄인다', () => {
    expect(formatRegionRestriction('전남광주통합특별시 강진군, 전남광주통합특별시 고흥군, 가, 나')).toBe(
      '전남광주통합특별시 강진군 외 3곳',
    );
  });
});

describe('regionOptions', () => {
  it('현재 선택지는 이름 그대로 보여준다', () => {
    const options = regionOptions([]);
    expect(options.map((o) => o.value)).toContain('전남광주통합특별시');
    expect(options.map((o) => o.value)).not.toContain('전라남도');
  });

  it('예전 이름으로 저장된 값은 사라지지 않도록 "(이전 이름)"을 붙여 덧붙인다', () => {
    const options = regionOptions(['서울특별시', '전라남도']);
    expect(options.at(-1)).toEqual({ value: '전라남도', label: '전라남도 (이전 이름)' });
    expect(options.filter((o) => o.value === '서울특별시')).toHaveLength(1);
  });

  it('빈 값은 덧붙이지 않는다', () => {
    expect(regionOptions([''])).toHaveLength(regionOptions([]).length);
  });
});
