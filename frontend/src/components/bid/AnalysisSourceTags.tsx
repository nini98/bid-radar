import { useState } from 'react';
import type { SourceTag } from '../../lib/analysisSources';

interface Props {
  attachmentIds: number[];
  tags: SourceTag[];
}

/** 출처 이름표. 누르면 전체 파일 이름이 보이고, 다시 누르면 짧은 이름으로 돌아간다 */
export default function AnalysisSourceTags({ attachmentIds, tags }: Props) {
  return attachmentIds.map((id) => {
    const tag = tags.find((candidate) => candidate.attachmentId === id);
    return tag ? <SourceTagButton key={id} tag={tag} /> : null;
  });
}

function SourceTagButton({ tag }: { tag: SourceTag }) {
  const [expanded, setExpanded] = useState(false);
  return (
    <button
      type="button"
      aria-expanded={expanded}
      title={tag.fileName}
      onClick={() => setExpanded((prev) => !prev)}
      className={`ml-1.5 inline-block max-w-full rounded px-1.5 py-0.5 text-left align-baseline text-xs font-normal break-all ${
        expanded ? 'bg-blue-50 text-blue-800' : 'bg-gray-100 text-gray-600 hover:bg-gray-200'
      }`}
    >
      {expanded ? tag.fileName : tag.label}
    </button>
  );
}
