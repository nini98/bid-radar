import { describe, expect, it } from 'vitest';
import { formatLicenseRestriction, licenseRestrictionDetail } from './license';
import type { LicenseGroup } from '../types/bid';

function group(groupNo: number, ...names: string[]): LicenseGroup {
  return {
    groupNo,
    licenses: names.map((name) => ({ code: null, name, permittedIndustries: [], mainFields: [] })),
  };
}

describe('formatLicenseRestriction', () => {
  it('정보를 받지 못하면 "-"', () => {
    expect(formatLicenseRestriction(null, 'Y')).toBe('-');
  });

  it('제한이 없으면 "없음"', () => {
    expect(formatLicenseRestriction([], 'N')).toBe('없음');
    expect(formatLicenseRestriction([], null)).toBe('없음');
  });

  it('목록은 제한 있음(Y)인데 면허 행이 없으면 "있음 (면허 정보 없음)"', () => {
    expect(formatLicenseRestriction([], 'Y')).toBe('있음 (면허 정보 없음)');
  });

  it('그룹끼리는 "또는", 같은 그룹 안은 "+"로 잇는다', () => {
    expect(formatLicenseRestriction([group(1, '건축공사업', '엔지니어링사업(구조)'), group(2, '토목건축공사업')], 'Y'))
      .toBe('건축공사업 + 엔지니어링사업(구조) 또는 토목건축공사업');
  });

  it('그룹이 4개 이상이면 처음 3개와 "외 N개"', () => {
    expect(formatLicenseRestriction([group(1, 'A'), group(2, 'B'), group(3, 'C'), group(4, 'D')], 'Y'))
      .toBe('A 또는 B 또는 C 외 1개');
  });
});

describe('licenseRestrictionDetail', () => {
  it('제한이 없거나 받지 못하면 없다', () => {
    expect(licenseRestrictionDetail(null)).toBeUndefined();
    expect(licenseRestrictionDetail([])).toBeUndefined();
  });

  it('그룹마다 줄을 나누고 허용 업종과 주력분야까지 적는다', () => {
    const groups: LicenseGroup[] = [
      {
        groupNo: 1,
        licenses: [
          {
            code: '5312',
            name: '의료기기판매업',
            permittedIndustries: [
              { code: '5307', name: '의약품판매업(의약품도매상)' },
              { code: '5332', name: '약국' },
            ],
            mainFields: [],
          },
        ],
      },
      {
        groupNo: 2,
        licenses: [
          { code: '4989', name: '지반조성ㆍ포장공사업', permittedIndustries: [], mainFields: [['포장공사', '토공사'], ['조경공사']] },
        ],
      },
    ];

    expect(licenseRestrictionDetail(groups)).toBe(
      [
        '의료기기판매업',
        '  허용 업종: 의약품판매업(의약품도매상), 약국',
        '또는 지반조성ㆍ포장공사업',
        '  주력분야: 포장공사 + 토공사 또는 조경공사',
      ].join('\n'),
    );
  });
});
