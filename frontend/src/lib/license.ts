import type { LicenseGroup, RestrictedLicense } from '../types/bid';

const SUMMARY_GROUP_LIMIT = 3;

function groupText(group: LicenseGroup): string {
  return group.licenses.map((license) => license.name).join(' + ');
}

/**
 * 상세 화면의 "업종 제한" 표시. 그룹끼리는 "또는", 같은 그룹 안은 "+"로 잇고,
 * 그룹이 4개 이상이면 처음 3개와 "외 N개"로 줄인다 (백엔드 점수 사유와 같은 규칙).
 *
 * @param industryFlag 목록 API의 업종제한 여부(Y/N). 면허 행이 없는데 Y면 "있음 (면허 정보 없음)"
 */
export function formatLicenseRestriction(groups: LicenseGroup[] | null, industryFlag: string | null): string {
  if (groups === null) return '-';
  if (groups.length === 0) {
    return industryFlag?.trim().toUpperCase() === 'Y' ? '있음 (면허 정보 없음)' : '없음';
  }
  const shown = groups.slice(0, SUMMARY_GROUP_LIMIT).map(groupText).join(' 또는 ');
  const rest = groups.length - SUMMARY_GROUP_LIMIT;
  return rest > 0 ? `${shown} 외 ${rest}개` : shown;
}

function licenseDetail(license: RestrictedLicense): string {
  const lines = [license.name];
  if (license.permittedIndustries.length > 0) {
    lines.push(`  허용 업종: ${license.permittedIndustries.map((industry) => industry.name).join(', ')}`);
  }
  if (license.mainFields.length > 0) {
    lines.push(`  주력분야: ${license.mainFields.map((fields) => fields.join(' + ')).join(' 또는 ')}`);
  }
  return lines.join('\n');
}

/** 마우스를 올렸을 때 보이는 전체 목록. 그룹마다 줄을 나누고 허용 업종과 주력분야까지 적는다. 제한이 없으면 undefined */
export function licenseRestrictionDetail(groups: LicenseGroup[] | null): string | undefined {
  if (!groups || groups.length === 0) return undefined;
  return groups
    .map((group, index) => {
      const prefix = index === 0 ? '' : '또는 ';
      return prefix + group.licenses.map(licenseDetail).join('\n+ ');
    })
    .join('\n');
}
