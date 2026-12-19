import { useState } from 'react';
import type { AnalysisItem, BidAnalysisResult as Result } from '../../types/analysis';
import type { BidAttachment } from '../../types/bid';
import { resolveSourceFileNames } from '../../lib/analysisView';

interface Props {
  result: Result;
  attachments: BidAttachment[];
}

// 실제 결과는 항목이 한 분류에 30개를 넘기도 해서, 처음엔 일부만 보여주고 나머지는 펼쳐서 본다
const COLLAPSED_ITEM_COUNT = 5;

const ITEM_GROUPS: { key: keyof Pick<Result, 'qualificationRequirements' | 'requiredDocuments' | 'risks' | 'checklist'>; label: string }[] = [
  { key: 'qualificationRequirements', label: '자격 요건' },
  { key: 'requiredDocuments', label: '제출 서류' },
  { key: 'risks', label: '위험 요소' },
  { key: 'checklist', label: '체크리스트' },
];

export default function BidAnalysisResult({ result, attachments }: Props) {
  return (
    <div className="space-y-4">
      <div>
        <h3 className="text-xs font-semibold text-gray-500 mb-1">요약</h3>
        <p className="text-sm text-gray-800 whitespace-pre-line">{result.summary}</p>
      </div>

      {ITEM_GROUPS.map(({ key, label }) => (
        <ItemGroup key={key} label={label} items={result[key]} attachments={attachments} />
      ))}
    </div>
  );
}

interface ItemGroupProps {
  label: string;
  items: AnalysisItem[];
  attachments: BidAttachment[];
}

function ItemGroup({ label, items, attachments }: ItemGroupProps) {
  const [expanded, setExpanded] = useState(false);
  const hiddenCount = items.length - COLLAPSED_ITEM_COUNT;
  const visibleItems = expanded ? items : items.slice(0, COLLAPSED_ITEM_COUNT);

  return (
    <div>
      <h3 className="text-xs font-semibold text-gray-500 mb-1">
        {label}
        {items.length > 0 && <span className="ml-1 font-normal text-gray-400">{items.length}</span>}
      </h3>
      {items.length === 0 ? (
        <p className="text-sm text-gray-400">문서에서 찾지 못했습니다.</p>
      ) : (
        <>
          <ul className="space-y-1.5 list-disc pl-5">
            {visibleItems.map((item, index) => {
              const sources = resolveSourceFileNames(item.sourceAttachmentIds, attachments);
              return (
                <li key={index} className="text-sm text-gray-800">
                  {item.text}
                  {sources.length > 0 && <span className="ml-1.5 text-xs text-gray-400">· {sources.join(', ')}</span>}
                </li>
              );
            })}
          </ul>
          {hiddenCount > 0 && (
            <button
              type="button"
              onClick={() => setExpanded((prev) => !prev)}
              className="mt-1.5 text-xs text-blue-600 hover:underline"
            >
              {expanded ? '접기' : `${hiddenCount}개 더 보기`}
            </button>
          )}
        </>
      )}
    </div>
  );
}
