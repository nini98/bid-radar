import { afterEach, describe, expect, it } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import BidCanceledNotice from './BidCanceledNotice';
import { resolveSourceFileNames, sourceFilesOf } from '../../lib/analysisView';
import type { AnalysisJob } from '../../types/analysis';
import type { BidAttachment } from '../../types/bid';

afterEach(cleanup);

describe('BidCanceledNotice', () => {
  it('취소된 공고에는 안내를 보여준다', () => {
    render(<BidCanceledNotice status="CANCELED" />);
    expect(screen.getByRole('alert').textContent).toContain('취소된 공고입니다');
  });

  it('진행 중인 공고에는 안내를 보여주지 않는다', () => {
    render(<BidCanceledNotice status="OPEN" />);
    expect(screen.queryByRole('alert')).toBeNull();
  });
});

describe('sourceFilesOf', () => {
  it('변경공고 전에 분석한 결과의 출처는 분석 작업이 읽은 파일에서 이름을 찾는다', () => {
    const current = [{ id: 2, fileName: '정정공고문.pdf' }] as BidAttachment[];
    const job = {
      documents: [{ attachmentId: 1, fileName: '공고문.pdf', status: 'SUCCESS', errorMessage: null, isTruncated: false }],
    } as unknown as AnalysisJob;

    const files = sourceFilesOf(current, job);

    expect(resolveSourceFileNames([1, 2], files)).toEqual(['공고문.pdf', '정정공고문.pdf']);
  });

  it('분석한 적 없으면 현재 첨부만 쓴다', () => {
    const current = [{ id: 2, fileName: '정정공고문.pdf' }] as BidAttachment[];

    expect(sourceFilesOf(current, null)).toEqual([{ id: 2, fileName: '정정공고문.pdf' }]);
  });
});
