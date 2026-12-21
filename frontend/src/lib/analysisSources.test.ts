import { describe, expect, it } from 'vitest';
import type { AnalysisSourceFile } from '../types/analysis';
import { findCommonSources, isNoticeFile, toSourceTags } from './analysisSources';

function files(...names: string[]): AnalysisSourceFile[] {
  return names.map((fileName, index) => ({
    attachmentId: index + 1,
    fileName,
    superseded: false,
    read: true,
    isTruncated: false,
  }));
}

const labels = (...names: string[]) => toSourceTags(files(...names)).map((tag) => tag.label);

describe('toSourceTags', () => {
  it('파일 이름으로 문서 종류를 짧은 이름표로 만든다', () => {
    expect(labels('AI 플랫폼 제안요청서(최종).hwp', '2. 과업 지시서.pdf', '공사시방서.pdf', '입찰공고문.pdf', 'RFP_v2.pdf')).toEqual([
      '제안요청서 1',
      '과업지시서',
      '시방서',
      '공고문',
      '제안요청서 2',
    ]);
  });

  it('같은 종류가 둘이면 번호를 붙인다', () => {
    expect(labels('입찰공고문.pdf', '과업지시서.pdf', '정정공고.pdf')).toEqual(['공고문 1', '과업지시서', '공고문 2']);
  });

  it('종류를 모르는 문서는 하나여도 번호를 붙인다', () => {
    expect(labels('용역설계서.hwp')).toEqual(['문서 1']);
  });

  it('한글 자모가 분리된 파일 이름도 알아본다', () => {
    expect(labels('제안요청서.pdf'.normalize('NFD'))).toEqual(['제안요청서']);
  });

  it('전체 파일 이름을 함께 담는다', () => {
    expect(toSourceTags(files('입찰공고문.pdf'))).toEqual([{ attachmentId: 1, label: '공고문', fileName: '입찰공고문.pdf' }]);
  });
});

describe('isNoticeFile', () => {
  it('이름표가 공고문인 파일만 공고문으로 본다', () => {
    expect(isNoticeFile('(수의견적 공고문)진입로 공사.pdf')).toBe(true);
    expect(isNoticeFile('[공고 제1호] 제안요청서.pdf')).toBe(false);
  });
});

describe('findCommonSources', () => {
  const item = (...sourceAttachmentIds: number[]) => ({ sourceAttachmentIds });

  it('모든 항목의 출처가 같으면 순서와 관계없이 그 출처를 돌려준다', () => {
    expect(findCommonSources([item(1, 2), item(2, 1)])).toEqual([1, 2]);
  });

  it('출처가 섞여 있거나 항목이 없으면 null이다', () => {
    expect(findCommonSources([item(1), item(1, 2)])).toBeNull();
    expect(findCommonSources([])).toBeNull();
  });
});
