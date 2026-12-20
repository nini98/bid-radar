import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { searchLicenses } from '../../api/code';
import type { LicenseCode } from '../../types/code';

const SEARCH_DELAY_MS = 250;

interface Props {
  selected: LicenseCode[];
  onChange: (next: LicenseCode[]) => void;
}

/**
 * 회사 보유 면허. 이름이나 코드를 입력하면 수집한 공고에 나온 면허가 후보로 나오고, 고르면 태그로 쌓인다.
 * 비슷한 이름이 많아 후보와 태그에 코드도 같이 보여준다.
 */
export default function LicenseSelect({ selected, onChange }: Props) {
  const [input, setInput] = useState('');
  const [keyword, setKeyword] = useState('');

  useEffect(() => {
    const timer = setTimeout(() => setKeyword(input.trim()), SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [input]);

  const { data: results = [], isFetching, isError } = useQuery({
    queryKey: ['codes', 'licenses', keyword],
    queryFn: () => searchLicenses(keyword),
    enabled: keyword.length > 0,
  });

  const add = (license: LicenseCode) => {
    if (!selected.some((item) => item.code === license.code)) {
      onChange([...selected, license]);
    }
    setInput('');
    setKeyword('');
  };

  const remove = (code: string) => {
    onChange(selected.filter((item) => item.code !== code));
  };

  const showResults = keyword.length > 0 && keyword === input.trim() && !isFetching;

  return (
    <div>
      <h2 className="text-sm font-semibold text-gray-900 mb-1">보유 면허</h2>
      <p className="text-xs text-gray-400 mb-3">공고의 업종 제한(면허)과 비교해 참가 가능 여부를 판정합니다.</p>
      <input
        type="text"
        value={input}
        onChange={(e) => setInput(e.target.value)}
        placeholder="면허 이름이나 코드로 검색"
        aria-label="보유 면허 검색"
        className="w-full text-sm border border-gray-200 rounded px-3 py-1.5 focus:outline-none focus:ring-1 focus:ring-blue-400"
      />

      {showResults && isError && <p className="mt-2 text-xs text-red-500">면허를 검색하지 못했습니다.</p>}
      {showResults && !isError && results.length === 0 && (
        <p className="mt-2 text-xs text-gray-500">
          검색 결과가 없습니다. 수집된 공고에 나온 면허만 고를 수 있습니다.
        </p>
      )}
      {showResults && !isError && results.length > 0 && (
        <ul className="mt-2 border border-gray-100 rounded divide-y divide-gray-50 max-h-60 overflow-y-auto">
          {results.map((license) => {
            const isSelected = selected.some((item) => item.code === license.code);
            return (
              <li key={license.code}>
                <button
                  type="button"
                  onClick={() => add(license)}
                  disabled={isSelected}
                  className="w-full flex items-center justify-between px-3 py-2 text-left text-sm hover:bg-gray-50 disabled:text-gray-300 disabled:hover:bg-transparent"
                >
                  <span>{license.name}</span>
                  <span className="text-xs text-gray-400">{isSelected ? '추가됨' : license.code}</span>
                </button>
              </li>
            );
          })}
        </ul>
      )}

      {selected.length > 0 && (
        <div className="flex flex-wrap gap-2 mt-3">
          {selected.map((license) => (
            <span
              key={license.code}
              className="flex items-center gap-1 px-2 py-1 text-xs bg-blue-50 text-blue-700 rounded"
            >
              {license.name}
              <span className="text-blue-300">{license.code}</span>
              <button
                type="button"
                onClick={() => remove(license.code)}
                aria-label={`${license.name} 삭제`}
                className="text-blue-300 hover:text-red-500"
              >
                ×
              </button>
            </span>
          ))}
        </div>
      )}
    </div>
  );
}
