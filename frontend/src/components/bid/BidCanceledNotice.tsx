import type { BidStatus } from '../../types/bid';

/** 나라장터에 취소공고가 올라온 공고. 목록에서는 빠지지만 상세 주소로 들어오면 이 안내를 보여준다 */
export default function BidCanceledNotice({ status }: { status: BidStatus }) {
  if (status !== 'CANCELED') return null;
  return (
    <div role="alert" className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
      취소된 공고입니다. 나라장터에 취소공고가 올라와 공고 목록에서 제외되었습니다.
    </div>
  );
}
