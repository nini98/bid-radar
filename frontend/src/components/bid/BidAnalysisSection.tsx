import type { AnalysisDetail } from '../../types/analysis';
import { getAnalysisView, type AnalysisButton, type AnalysisView, type RevisionNotice } from '../../lib/analysisView';
import { formatInstant } from '../../lib/format';
import BidAnalysisResult from './BidAnalysisResult';

interface Props {
  analysis: AnalysisDetail | undefined;
  isLoading: boolean;
  /** 분석 정보를 불러오지 못했을 때의 메시지. 없으면 null */
  loadError: string | null;
  onReload: () => void;
  isRequesting: boolean;
  /** 분석 요청이 실패했을 때의 메시지 (409 제외). 없으면 null */
  requestError: string | null;
  onRequest: () => void;
  /** 나라장터 공고 정보의 금액. 없으면 null */
  noticeBudget: number | null;
}

const BUTTON_LABELS: Record<AnalysisButton, string> = {
  START: 'AI 분석 시작',
  RETRY: '다시 분석',
  REANALYZE: '다시 분석',
};

const REANALYZE_CONFIRM = '이미 분석 결과가 있습니다. 다시 분석할까요? (분석할 때마다 비용이 발생합니다)';

export default function BidAnalysisSection({
  analysis,
  isLoading,
  loadError,
  onReload,
  isRequesting,
  requestError,
  onRequest,
  noticeBudget,
}: Props) {
  if (isLoading) {
    return (
      <SectionFrame>
        <p className="text-sm text-gray-400">분석 정보를 불러오는 중...</p>
      </SectionFrame>
    );
  }

  if (loadError || !analysis) {
    return (
      <SectionFrame>
        <div className="flex items-center justify-between">
          <p className="text-sm text-gray-500">{loadError ?? '분석 정보를 불러오지 못했습니다.'}</p>
          <ActionButton label="다시 시도" disabled={false} onClick={onReload} />
        </div>
      </SectionFrame>
    );
  }

  const view = getAnalysisView(analysis);

  const handleClick = () => {
    if (view.button === 'REANALYZE' && !window.confirm(REANALYZE_CONFIRM)) return;
    onRequest();
  };

  return (
    <SectionFrame
      action={
        view.button && (
          <ActionButton label={BUTTON_LABELS[view.button]} disabled={isRequesting} onClick={handleClick} primary={view.button === 'START'} />
        )
      }
    >
      <div className="space-y-3">
        {requestError && <Notice tone="red">{requestError}</Notice>}
        <StatusArea view={view} />
        {view.result && (
          <div className={view.isPreviousResult ? 'pt-3 border-t border-gray-100' : ''}>
            {view.isPreviousResult ? (
              <p className="text-xs text-gray-500 mb-3">이전 분석 결과 ({formatInstant(view.result.analyzedAt)})</p>
            ) : (
              <p className="text-xs text-gray-400 mb-3">{formatInstant(view.result.analyzedAt)} 분석</p>
            )}
            {view.revisionNotice && (
              <div className="mb-3">
                <Notice tone="yellow">{REVISION_NOTICES[view.revisionNotice]}</Notice>
              </div>
            )}
            {view.isNoticeUnread && (
              <div className="mb-3">
                <Notice tone="yellow">공고문을 읽지 못하고 정리한 결과입니다. 탈락 조건이 빠졌을 수 있습니다. 공고문 원문을 꼭 확인하세요.</Notice>
              </div>
            )}
            <BidAnalysisResult result={view.result} noticeBudget={noticeBudget} />
          </div>
        )}
      </div>
    </SectionFrame>
  );
}

function StatusArea({ view }: { view: AnalysisView }) {
  const { phase, latestJob } = view;

  if (view.showNotAnalyzable && !view.result) {
    return <p className="text-sm text-gray-500">분석할 수 있는 첨부파일(PDF·HWP·HWPX)이 없습니다.</p>;
  }

  if (view.showOutdated) {
    return (
      <Notice tone="blue">
        <p className="font-medium">분석 화면이 바뀌었습니다. 다시 분석해 주세요.</p>
        <p className="mt-1 text-xs">이전에 분석한 결과는 새 화면에 맞지 않아 보여주지 않습니다. 다시 분석하면 비용이 발생합니다.</p>
      </Notice>
    );
  }

  if (phase === 'NONE') {
    return <p className="text-sm text-gray-500">아직 분석하지 않았습니다. 첨부파일을 AI가 읽고 탈락 조건·평가 방식·일정·준비 서류를 정리합니다.</p>;
  }

  if (phase === 'IN_PROGRESS' && latestJob) {
    return (
      <Notice tone="blue">
        <p className="font-medium">분석 중입니다 (보통 1~2분)</p>
        {latestJob.documents.length > 0 && (
          <ul className="mt-1 text-xs text-blue-700 space-y-0.5">
            {latestJob.documents.map((doc) => (
              <li key={doc.attachmentId}>· {doc.fileName}</li>
            ))}
          </ul>
        )}
      </Notice>
    );
  }

  if (phase === 'FAILED' && latestJob) {
    return (
      <Notice tone="red">
        <p className="font-medium">분석에 실패했습니다. {latestJob.errorMessage}</p>
        <FailedDocumentList view={view} />
      </Notice>
    );
  }

  if (phase === 'DONE' && latestJob) {
    const total = latestJob.documents.length;
    const hasFailed = view.failedDocuments.length > 0;
    if (!hasFailed && view.truncatedFileNames.length === 0) return null;
    return (
      <Notice tone="yellow">
        {hasFailed && (
          <>
            <p className="font-medium">
              {total}개 문서 중 {total - view.failedDocuments.length}개만 읽고 정리했습니다.
            </p>
            <FailedDocumentList view={view} />
          </>
        )}
        {view.truncatedFileNames.map((name, index) => (
          <p key={index} className={hasFailed ? 'mt-1' : ''}>
            {name}은(는) 길어서 뒷부분은 분석하지 못했습니다.
          </p>
        ))}
      </Notice>
    );
  }

  return null;
}

function FailedDocumentList({ view }: { view: AnalysisView }) {
  if (view.failedDocuments.length === 0) return null;
  return (
    <ul className="mt-1 text-xs space-y-0.5">
      {view.failedDocuments.map((doc) => (
        <li key={doc.attachmentId}>
          · {doc.fileName}: {doc.errorMessage ?? '이유를 알 수 없습니다.'}
        </li>
      ))}
    </ul>
  );
}

const NOTICE_TONES = {
  blue: 'bg-blue-50 text-blue-800',
  red: 'bg-red-50 text-red-700',
  yellow: 'bg-yellow-50 text-yellow-800',
} as const;

const REVISION_NOTICES: Record<RevisionNotice, string> = {
  REANALYZE:
    '분석한 뒤 변경공고가 올라와 첨부파일이 바뀌었습니다. 아래 결과는 바뀌기 전 첨부로 만든 것입니다. 다시 분석하면 바뀐 첨부로 분석합니다.',
  NOT_ANALYZABLE:
    '분석한 뒤 변경공고가 올라와 첨부파일이 바뀌었습니다. 아래 결과는 바뀌기 전 첨부로 만든 것입니다. 바뀐 첨부파일 중 분석할 수 있는 파일이 없습니다.',
};

function Notice({ tone, children }: { tone: keyof typeof NOTICE_TONES; children: React.ReactNode }) {
  return <div className={`rounded px-3 py-2 text-sm ${NOTICE_TONES[tone]}`}>{children}</div>;
}

function SectionFrame({ action, children }: { action?: React.ReactNode; children: React.ReactNode }) {
  return (
    <section className="bg-white rounded-lg border border-gray-100 p-5">
      <div className="flex items-center justify-between mb-3">
        <h2 className="text-sm font-semibold text-gray-900">AI 분석</h2>
        {action}
      </div>
      {children}
    </section>
  );
}

interface ActionButtonProps {
  label: string;
  disabled: boolean;
  onClick: () => void;
  primary?: boolean;
}

function ActionButton({ label, disabled, onClick, primary = false }: ActionButtonProps) {
  const style = primary
    ? 'bg-blue-600 text-white hover:bg-blue-700 disabled:hover:bg-blue-600'
    : 'border border-gray-200 text-gray-700 hover:bg-gray-50 disabled:hover:bg-transparent';
  return (
    <button type="button" onClick={onClick} disabled={disabled} className={`text-sm px-3 py-1.5 rounded disabled:opacity-50 ${style}`}>
      {label}
    </button>
  );
}
