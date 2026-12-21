import { Link } from 'react-router-dom';
import type { MatchResult } from '../../types/bid';
import { eligibilityTypeLabel, needsProfileForEligibility } from '../../lib/eligibility';
import EligibilityBadge from './EligibilityBadge';

interface Props {
  matchResult: MatchResult | null;
}

/** 참가 자격 판정. 판정이 없으면(프로필 없음, 계산 실패, 재계산 전) 적합도 영역이 안내하므로 숨긴다 */
export default function BidEligibilitySection({ matchResult }: Props) {
  if (!matchResult?.eligibility) return null;

  const checks = matchResult.eligibilityChecks ?? [];

  return (
    <section className="bg-white rounded-lg border border-gray-100 p-5">
      <div className="flex items-center justify-between mb-3">
        <h2 className="text-sm font-semibold text-gray-900">참가 자격</h2>
        <EligibilityBadge status={matchResult.eligibility} />
      </div>

      <ul className="text-sm divide-y divide-gray-50">
        {checks.map((check) => (
          <li key={check.type} className="flex justify-between items-start gap-4 py-2">
            <div className="min-w-0">
              <p className="text-gray-700">{eligibilityTypeLabel(check.type)}</p>
              <p className="text-xs text-gray-400 mt-0.5 break-words">{check.reason}</p>
            </div>
            <EligibilityBadge status={check.status} />
          </li>
        ))}
      </ul>

      {needsProfileForEligibility(matchResult.eligibility, checks) && (
        <p className="text-sm text-gray-500 mt-2">
          회사 프로필에 소재지와 보유 면허를 등록하면 참가 자격을 판정할 수 있습니다.{' '}
          <Link to="/company/profile" className="text-blue-600 hover:underline">
            프로필 설정하기
          </Link>
        </p>
      )}

      <p className="text-xs text-gray-400 mt-3">
        나라장터 공고 정보의 지역·면허 제한만으로 판정한 결과입니다. 실제 참가 자격은 공고문에서 확인하세요.
      </p>
    </section>
  );
}
