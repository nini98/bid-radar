import type { AnalysisSourceFile } from '../types/analysis';

/** 화면에 보이는 출처. label은 짧은 이름표("공고문"), fileName은 전체 파일 이름 */
export interface SourceTag {
  attachmentId: number;
  label: string;
  fileName: string;
}

const NOTICE_LABEL = '공고문';
const UNKNOWN_LABEL = '문서';

// 앞에 있을수록 먼저 본다. 백엔드 AnalysisTargetSelector의 순서와 맞춘다 ("과업지시서(공고용)"은 과업지시서)
const LABEL_KEYWORDS: [keyword: string, label: string][] = [
  ['제안요청', '제안요청서'],
  ['rfp', '제안요청서'],
  ['과업', '과업지시서'],
  ['규격서', '규격서'],
  ['사양서', '사양서'],
  ['시방서', '시방서'],
  ['구매설명', '구매설명서'],
  ['공고', NOTICE_LABEL],
  ['평가', '평가기준'],
];

function toLabel(fileName: string): string {
  // macOS에서 만든 파일 이름은 한글 자모가 분리돼 있어(NFD) 합친 뒤 비교한다
  const name = fileName.normalize('NFC').replace(/\s+/g, '').toLowerCase();
  return LABEL_KEYWORDS.find(([keyword]) => name.includes(keyword))?.[1] ?? UNKNOWN_LABEL;
}

export function isNoticeFile(fileName: string): boolean {
  return toLabel(fileName) === NOTICE_LABEL;
}

/**
 * 파일마다 이름표를 붙인다. 같은 종류가 둘 이상이면 "공고문 1", "공고문 2"로 구분하고,
 * 종류를 모르는 문서는 하나여도 "문서 1"로 적는다.
 */
export function toSourceTags(files: AnalysisSourceFile[]): SourceTag[] {
  const labels = files.map((file) => toLabel(file.fileName));
  return files.map((file, index) => {
    const label = labels[index];
    const needsNumber = label === UNKNOWN_LABEL || labels.filter((other) => other === label).length > 1;
    const number = labels.slice(0, index + 1).filter((other) => other === label).length;
    return { attachmentId: file.attachmentId, label: needsNumber ? `${label} ${number}` : label, fileName: file.fileName };
  });
}

/** 묶음의 모든 항목이 같은 문서에서 나왔으면 그 출처를, 섞여 있거나 비어 있으면 null을 돌려준다 */
export function findCommonSources(items: { sourceAttachmentIds: number[] }[]): number[] | null {
  if (items.length === 0) return null;
  const keys = new Set(items.map((item) => [...item.sourceAttachmentIds].sort((a, b) => a - b).join()));
  return keys.size === 1 ? items[0].sourceAttachmentIds : null;
}
