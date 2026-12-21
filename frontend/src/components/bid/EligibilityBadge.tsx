import type { EligibilityStatus } from '../../types/bid';
import { eligibilityLabel, eligibilityStyle } from '../../lib/eligibility';

interface Props {
  /** null이면 아직 판정이 없는 공고(계산 전·실패)라 아무것도 보여주지 않는다 */
  status: EligibilityStatus | null | undefined;
}

export default function EligibilityBadge({ status }: Props) {
  if (!status) return null;

  return (
    <span className={`shrink-0 text-xs font-semibold px-2 py-0.5 rounded ${eligibilityStyle(status)}`}>
      {eligibilityLabel(status)}
    </span>
  );
}
