import { afterEach, describe, expect, it } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import type { AnalysisReport, AnalysisReportItem, BidAnalysisResult as Result } from '../../types/analysis';
import BidAnalysisResult from './BidAnalysisResult';

afterEach(cleanup);

function item(title: string, ...sourceAttachmentIds: number[]): AnalysisReportItem {
  return { title, detail: '', sourceAttachmentIds };
}

function result(overrides: Partial<AnalysisReport> = {}): Result {
  return {
    jobId: 1,
    analyzedAt: '2026-12-21T06:00:00Z',
    report: {
      overview: { title: 'AI서버 구매', work: '서버를 납품합니다.', amount: null, period: null, awardMethod: null, participation: null },
      disqualifiers: [],
      evaluation: { technicalWeight: null, priceWeight: null, items: [] },
      schedule: [],
      documentGroups: [],
      documentsNote: null,
      burdens: [],
      questions: [],
      constructionDetails: [],
      ...overrides,
    },
    sourceFiles: [
      { attachmentId: 1, fileName: '제안요청서.hwp', superseded: false, read: true, isTruncated: false },
      { attachmentId: 2, fileName: '입찰공고문.pdf', superseded: false, read: true, isTruncated: false },
    ],
  };
}

describe('BidAnalysisResult - 금액', () => {
  const overview = { title: '제목', work: '하는 일', amount: '5억 원', period: null, awardMethod: null, participation: null };

  it('문서에 금액이 있으면 문서의 금액을 보여준다', () => {
    render(<BidAnalysisResult result={result({ overview })} noticeBudget={102_000_000} />);
    expect(screen.getByText('5억 원')).toBeTruthy();
    expect(screen.queryByText('금액 (나라장터 공고 정보)')).toBeNull();
  });

  it('문서에 없으면 나라장터 금액을 출처와 함께 보여준다', () => {
    render(<BidAnalysisResult result={result()} noticeBudget={102_000_000} />);
    expect(screen.getByText('금액 (나라장터 공고 정보)')).toBeTruthy();
    expect(screen.getByText('102,000,000원')).toBeTruthy();
  });

  it('어디에도 없으면 확인되지 않음으로 보여준다', () => {
    render(<BidAnalysisResult result={result()} noticeBudget={null} />);
    expect(screen.getByText('확인되지 않음')).toBeTruthy();
  });
});

describe('BidAnalysisResult - 비어 있는 묶음', () => {
  it('탈락 조건·평가 방식·일정·준비 서류는 찾지 못했다고 알리고, 나머지는 숨긴다', () => {
    render(<BidAnalysisResult result={result()} noticeBudget={null} />);
    expect(screen.getAllByText('문서에서 찾지 못했습니다. 원문을 확인하세요.')).toHaveLength(4);
    expect(screen.queryByText('부담 조건')).toBeNull();
    expect(screen.queryByText('발주처에 물어볼 것')).toBeNull();
    expect(screen.queryByText(/시공 세부 기준/)).toBeNull();
  });
});

describe('BidAnalysisResult - 목록과 출처', () => {
  it('탈락 조건은 많아도 모두 보여준다', () => {
    const items = Array.from({ length: 20 }, (_, n) => item(`조건 ${n}`, 2));
    render(<BidAnalysisResult result={result({ disqualifiers: items })} noticeBudget={null} />);
    expect(screen.getAllByText(/^조건 \d+$/)).toHaveLength(20);
  });

  it('묶음의 출처가 모두 같으면 이름표를 한 번만, 섞이면 항목마다 붙인다', () => {
    const { rerender } = render(
      <BidAnalysisResult result={result({ disqualifiers: [item('가', 2), item('나', 2)] })} noticeBudget={null} />,
    );
    expect(screen.getAllByRole('button', { name: '공고문' })).toHaveLength(1);

    rerender(<BidAnalysisResult result={result({ disqualifiers: [item('가', 2), item('나', 1, 2)] })} noticeBudget={null} />);
    expect(screen.getAllByRole('button', { name: '공고문' })).toHaveLength(2);
    expect(screen.getAllByRole('button', { name: '제안요청서' })).toHaveLength(1);
  });

  it('이름표를 누르면 전체 파일 이름이 보이고, 다시 누르면 돌아온다', () => {
    render(<BidAnalysisResult result={result({ disqualifiers: [item('가', 2)] })} noticeBudget={null} />);
    fireEvent.click(screen.getByRole('button', { name: '공고문' }));
    fireEvent.click(screen.getByRole('button', { name: '입찰공고문.pdf' }));
    expect(screen.getByRole('button', { name: '공고문' })).toBeTruthy();
  });

  it('비중의 합이 100일 때만 막대를 보여준다', () => {
    const { rerender } = render(
      <BidAnalysisResult result={result({ evaluation: { technicalWeight: 80, priceWeight: 20, items: [] } })} noticeBudget={null} />,
    );
    expect(screen.getByText('기술 80')).toBeTruthy();

    rerender(<BidAnalysisResult result={result({ evaluation: { technicalWeight: 80, priceWeight: null, items: [] } })} noticeBudget={null} />);
    expect(screen.queryByText('기술 80')).toBeNull();
  });
});
