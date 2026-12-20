import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import LicenseSelect from './LicenseSelect';
import * as codeApi from '../../api/code';
import type { LicenseCode } from '../../types/code';

vi.mock('../../api/code');

const SOFTWARE: LicenseCode = { code: '1468', name: '소프트웨어사업자(컴퓨터관련서비스사업)' };
const PACKAGE: LicenseCode = { code: '1426', name: '소프트웨어사업자(패키지소프트웨어개발.공급사업)' };

function Harness({ initial = [] }: { initial?: LicenseCode[] }) {
  const [selected, setSelected] = useState<LicenseCode[]>(initial);
  return (
    <>
      <LicenseSelect selected={selected} onChange={setSelected} />
      <output data-testid="codes">{selected.map((license) => license.code).join(',')}</output>
    </>
  );
}

function setup(initial?: LicenseCode[]) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <Harness initial={initial} />
    </QueryClientProvider>,
  );
}

function search(keyword: string) {
  fireEvent.change(screen.getByLabelText('보유 면허 검색'), { target: { value: keyword } });
}

describe('LicenseSelect', () => {
  afterEach(cleanup);

  beforeEach(() => {
    vi.mocked(codeApi.searchLicenses).mockReset();
  });

  it('검색 결과에서 고른 면허가 태그로 쌓이고 검색창은 비워진다', async () => {
    vi.mocked(codeApi.searchLicenses).mockResolvedValue([SOFTWARE, PACKAGE]);
    setup();

    search('소프트');
    fireEvent.click(await screen.findByRole('button', { name: /컴퓨터관련서비스사업/ }));

    expect(codeApi.searchLicenses).toHaveBeenCalledWith('소프트');
    expect(screen.getByTestId('codes')).toHaveTextContent('1468');
    expect(screen.getByLabelText('보유 면허 검색')).toHaveValue('');
  });

  it('이미 고른 면허는 후보에서 "추가됨"으로 보이고 다시 추가되지 않는다', async () => {
    vi.mocked(codeApi.searchLicenses).mockResolvedValue([SOFTWARE]);
    setup([SOFTWARE]);

    search('소프트');
    const candidate = await screen.findByRole('button', { name: /추가됨/ });
    fireEvent.click(candidate);

    expect(candidate).toBeDisabled();
    expect(screen.getByTestId('codes')).toHaveTextContent(/^1468$/);
  });

  it('태그의 삭제 버튼을 누르면 그 면허가 빠진다', () => {
    setup([SOFTWARE, PACKAGE]);

    fireEvent.click(screen.getByRole('button', { name: `${SOFTWARE.name} 삭제` }));

    expect(screen.getByTestId('codes')).toHaveTextContent(/^1426$/);
  });

  it('검색 결과가 없으면 수집된 공고의 면허만 고를 수 있다고 안내한다', async () => {
    vi.mocked(codeApi.searchLicenses).mockResolvedValue([]);
    setup();

    search('없는면허');

    expect(await screen.findByText(/수집된 공고에 나온 면허만 고를 수 있습니다/)).toBeInTheDocument();
  });
});
