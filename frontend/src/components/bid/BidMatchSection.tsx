import { Link } from 'react-router-dom';
import type { MatchResult } from '../../types/bid';
import MatchBadge from './MatchBadge';
import { getMatchBreakdown } from '../../lib/matchBreakdown';
import { isNoScore } from '../../lib/matchBadge';

interface Props {
  matchResult: MatchResult | null;
}

export default function BidMatchSection({ matchResult }: Props) {
  if (!matchResult) {
    return (
      <section className="bg-white rounded-lg border border-gray-100 p-5">
        <h2 className="text-sm font-semibold text-gray-900 mb-3">적합도</h2>
        <p className="text-sm text-gray-500">
          회사 프로필을 설정하면 이 공고의 적합도를 확인할 수 있습니다.{' '}
          <Link to="/company/profile" className="text-blue-600 hover:underline">
            프로필 설정하기
          </Link>
        </p>
      </section>
    );
  }

  if (matchResult.status === 'FAILED') {
    return (
      <section className="bg-white rounded-lg border border-gray-100 p-5">
        <div className="flex items-center justify-between mb-3">
          <h2 className="text-sm font-semibold text-gray-900">적합도</h2>
          <MatchBadge matchResult={matchResult} />
        </div>
        <p className="text-sm text-gray-500">
          이 공고의 적합도 계산에 실패했습니다. 회사 프로필을 다시 저장하면 재계산을 시도할 수 있습니다.{' '}
          <Link to="/company/profile" className="text-blue-600 hover:underline">
            프로필로 이동
          </Link>
        </p>
      </section>
    );
  }

  const breakdown = getMatchBreakdown(matchResult.ruleScores ?? [], matchResult.totalScore);

  return (
    <section className="bg-white rounded-lg border border-gray-100 p-5">
      <div className="flex items-center justify-between mb-3">
        <h2 className="text-sm font-semibold text-gray-900">적합도</h2>
        <MatchBadge matchResult={matchResult} />
      </div>

      {breakdown ? (
        <ul className="text-sm divide-y divide-gray-50">
          {breakdown.rows.map((row) => (
            <li key={row.ruleName} className="flex justify-between gap-4 py-2">
              <div className="min-w-0">
                <p className="text-gray-700">{row.label}</p>
                {row.reason && <p className="text-xs text-gray-400 mt-0.5 break-words">{row.reason}</p>}
              </div>
              <span className={`shrink-0 ${row.excluded ? 'text-gray-400' : 'text-gray-800'}`}>{row.scoreText}</span>
            </li>
          ))}
          {breakdown.noScore ? (
            <li className="pt-3">
              <NoScoreNotice />
            </li>
          ) : (
            <li className="flex justify-between gap-4 pt-3 font-medium">
              <span className="text-gray-900">합계</span>
              <span className="text-gray-900">{breakdown.totalText}</span>
            </li>
          )}
        </ul>
      ) : isNoScore(matchResult) ? (
        <NoScoreNotice />
      ) : (
        matchResult.scoreReason && (
          <p className="text-sm text-gray-700 whitespace-pre-line">{matchResult.scoreReason}</p>
        )
      )}
    </section>
  );
}

/** 채점할 조건이 없어 총점이 없을 때 합계 자리에 보여주는 안내 (Issue #92) */
function NoScoreNotice() {
  return (
    <p className="text-sm text-gray-500">
      채점할 조건이 없습니다. 회사 프로필에 기술 태그·사업 분야나 입찰 선호를 등록하면 적합도가 나옵니다.{' '}
      <Link to="/company/profile" className="text-blue-600 hover:underline">
        프로필 설정하기
      </Link>
    </p>
  );
}
