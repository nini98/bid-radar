import type { ReactNode } from 'react';
import type { AnalysisReportItem, AnalysisOverview, BidAnalysisResult as Result } from '../../types/analysis';
import { findCommonSources, toSourceTags, type SourceTag } from '../../lib/analysisSources';
import AnalysisSourceTags from './AnalysisSourceTags';

interface Props {
  result: Result;
  /** 나라장터 공고 정보의 금액. 문서에 금액이 없을 때 대신 보여준다 */
  noticeBudget: number | null;
}

/** AI 분석 결과를 입찰 검토 순서로 보여준다. 탈락 조건·일정·서류는 놓치면 안 되므로 접거나 자르지 않는다 */
export default function BidAnalysisResult({ result, noticeBudget }: Props) {
  const { report, sourceFiles } = result;
  const tags = toSourceTags(sourceFiles);
  const { technicalWeight, priceWeight, items: evaluationItems } = report.evaluation;
  const hasWeights = technicalWeight !== null && priceWeight !== null && technicalWeight + priceWeight === 100;

  return (
    <div className="space-y-6 break-keep">
      <OverviewGroup overview={report.overview} noticeBudget={noticeBudget} />

      <div className="-mx-5 bg-red-50 px-5 py-4">
        <Group title="놓치면 탈락" titleClass="text-red-700" sources={findCommonSources(report.disqualifiers)} tags={tags}>
          <ItemList items={report.disqualifiers} tags={tags} />
        </Group>
      </div>

      <Group title="평가 방식" sources={findCommonSources(evaluationItems)} tags={tags}>
        {hasWeights && <WeightBar technical={technicalWeight} price={priceWeight} />}
        {(evaluationItems.length > 0 || !hasWeights) && <ItemList items={evaluationItems} tags={tags} />}
      </Group>

      <Group title="일정" sources={findCommonSources(report.schedule)} tags={tags}>
        {report.schedule.length === 0 ? (
          <NotFound />
        ) : (
          <ul className="space-y-2">
            {report.schedule.map((item, index) => (
              <li key={index} className="text-sm sm:grid sm:grid-cols-[9rem_minmax(0,1fr)] sm:gap-3">
                <p className="font-semibold tabular-nums text-gray-900">{item.when}</p>
                <ItemBody item={item} tags={tags} showSources={!findCommonSources(report.schedule)} />
              </li>
            ))}
          </ul>
        )}
      </Group>

      <Group title="준비 서류" sources={findCommonSources(report.documentGroups)} tags={tags}>
        {report.documentGroups.length === 0 ? (
          <NotFound />
        ) : (
          <div className="space-y-3">
            {report.documentGroups.map((group, index) => (
              <div key={index} className="text-sm">
                <h4 className="font-semibold text-gray-800">
                  {group.stage} <span className="font-normal text-gray-500">{group.documents.length}</span>
                  {!findCommonSources(report.documentGroups) && (
                    <AnalysisSourceTags attachmentIds={group.sourceAttachmentIds} tags={tags} />
                  )}
                </h4>
                <ul className="mt-1 list-disc space-y-0.5 pl-5 text-gray-800">
                  {group.documents.map((document, documentIndex) => (
                    <li key={documentIndex}>{document}</li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        )}
        {report.documentsNote && <p className="mt-2 text-sm text-gray-600">{report.documentsNote}</p>}
      </Group>

      {report.burdens.length > 0 && (
        <Group title="부담 조건" sources={findCommonSources(report.burdens)} tags={tags}>
          <ItemList items={report.burdens} tags={tags} />
        </Group>
      )}

      {report.questions.length > 0 && (
        <Group title="발주처에 물어볼 것" sources={findCommonSources(report.questions)} tags={tags}>
          <ItemList items={report.questions} tags={tags} />
        </Group>
      )}

      {report.constructionDetails.length > 0 && (
        <details>
          <summary className="cursor-pointer text-sm font-semibold text-gray-900">
            시공 세부 기준 {report.constructionDetails.length}개 보기
          </summary>
          <div className="mt-2">
            <ItemList items={report.constructionDetails} tags={tags} alwaysShowSources />
          </div>
        </details>
      )}

      <Group title="분석한 문서" sources={null} tags={tags}>
        <ul className="space-y-1.5 text-sm">
          {sourceFiles.map((file, index) => (
            <li key={file.attachmentId} className="flex items-baseline gap-2">
              <span className="shrink-0 rounded bg-gray-100 px-1.5 py-0.5 text-xs text-gray-600">{tags[index].label}</span>
              <span className="break-all text-gray-700">
                {file.fileName}
                {!file.read && <span className="ml-1.5 text-red-600">읽지 못함</span>}
                {file.isTruncated && <span className="ml-1.5 text-yellow-700">앞부분만 읽음</span>}
              </span>
            </li>
          ))}
        </ul>
      </Group>
    </div>
  );
}

function OverviewGroup({ overview, noticeBudget }: { overview: AnalysisOverview; noticeBudget: number | null }) {
  const usesNoticeBudget = !overview.amount && noticeBudget !== null;
  const amount = overview.amount || (noticeBudget !== null ? `${noticeBudget.toLocaleString()}원` : '확인되지 않음');
  const facts = [
    { label: usesNoticeBudget ? '금액 (나라장터 공고 정보)' : '금액', value: amount },
    { label: '기간', value: overview.period },
    { label: '낙찰 방식', value: overview.awardMethod },
    { label: '참여 방식', value: overview.participation },
  ];

  return (
    <div>
      <h3 className="text-lg font-semibold leading-snug text-gray-900">{overview.title}</h3>
      <p className="mt-1 text-sm text-gray-700">{overview.work}</p>
      <dl className="mt-3 grid grid-cols-1 gap-x-6 gap-y-2 text-sm sm:grid-cols-2">
        {facts.map(({ label, value }) => (
          <div key={label}>
            <dt className="text-gray-500">{label}</dt>
            <dd className={value ? 'font-semibold text-gray-900' : 'text-gray-500'}>{value || '문서에서 찾지 못함'}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

interface GroupProps {
  title: string;
  titleClass?: string;
  /** 묶음 전체가 같은 문서에서 나왔을 때 제목 옆에 한 번만 붙이는 출처 */
  sources: number[] | null;
  tags: SourceTag[];
  children: ReactNode;
}

function Group({ title, titleClass = 'text-gray-900', sources, tags, children }: GroupProps) {
  return (
    <div>
      <h3 className={`mb-2 text-sm font-semibold ${titleClass}`}>
        {title}
        {sources && <AnalysisSourceTags attachmentIds={sources} tags={tags} />}
      </h3>
      {children}
    </div>
  );
}

interface ItemListProps {
  items: AnalysisReportItem[];
  tags: SourceTag[];
  /** 제목 옆에 출처를 붙일 자리가 없는 묶음 */
  alwaysShowSources?: boolean;
}

function ItemList({ items, tags, alwaysShowSources = false }: ItemListProps) {
  if (items.length === 0) return <NotFound />;
  const showSources = alwaysShowSources || !findCommonSources(items);
  return (
    <ul className="space-y-2">
      {items.map((item, index) => (
        <li key={index} className="text-sm">
          <ItemBody item={item} tags={tags} showSources={showSources} />
        </li>
      ))}
    </ul>
  );
}

function ItemBody({ item, tags, showSources }: { item: AnalysisReportItem; tags: SourceTag[]; showSources: boolean }) {
  return (
    <div>
      <p className="font-medium text-gray-900">
        {item.title}
        {showSources && <AnalysisSourceTags attachmentIds={item.sourceAttachmentIds} tags={tags} />}
      </p>
      {item.detail && <p className="text-gray-600">{item.detail}</p>}
    </div>
  );
}

function WeightBar({ technical, price }: { technical: number; price: number }) {
  return (
    <div className="mb-2 flex h-8 overflow-hidden rounded text-xs font-semibold">
      {technical > 0 && (
        <span className="flex items-center justify-center whitespace-nowrap bg-blue-600 text-white" style={{ width: `${technical}%` }}>
          기술 {technical}
        </span>
      )}
      {price > 0 && (
        <span className="flex items-center justify-center whitespace-nowrap bg-blue-100 text-blue-900" style={{ width: `${price}%` }}>
          가격 {price}
        </span>
      )}
    </div>
  );
}

function NotFound() {
  return <p className="text-sm text-gray-600">문서에서 찾지 못했습니다. 원문을 확인하세요.</p>;
}
