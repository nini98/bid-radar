import { REGIONS } from '../constants/region';

const DELIMITER = ', ';

/**
 * 상세 화면의 "지역 제한" 표시. 서버 값은 참가 가능 지역을 ", "로 이어 붙인 문자열이다.
 * null은 정보를 받지 못함, 빈 문자열은 제한 없음. 4곳 이상이면 "첫 지역 외 N곳"으로 줄인다 (백엔드 점수 사유와 같은 규칙).
 */
export function formatRegionRestriction(value: string | null): string {
  if (value === null) return '-';
  const names = splitRegions(value);
  if (names.length === 0) return '없음';
  if (names.length <= 3) return names.join(DELIMITER);
  return `${names[0]} 외 ${names.length - 1}곳`;
}

export function splitRegions(value: string): string[] {
  return value
    .split(DELIMITER)
    .map((name) => name.trim())
    .filter((name) => name.length > 0);
}

export interface RegionOption {
  value: string;
  label: string;
}

/**
 * 지역 선택지. 예전 선택지(강원도 등)로 이미 저장된 값은 현재 목록에 없어도 사라지지 않도록
 * "(이전 이름)"을 붙여 함께 보여준다. 점수 계산은 백엔드가 예전 이름도 같은 지역으로 본다.
 */
export function regionOptions(selected: string[]): RegionOption[] {
  const legacy = selected.filter((value) => value && !REGIONS.includes(value));
  return [
    ...REGIONS.map((value) => ({ value, label: value })),
    ...legacy.map((value) => ({ value, label: `${value} (이전 이름)` })),
  ];
}
