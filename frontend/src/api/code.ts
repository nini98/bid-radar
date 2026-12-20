import api from '../lib/axios';
import type { CodeItem, LicenseCode } from '../types/code';

export async function fetchTechTags(): Promise<CodeItem[]> {
  return api.get('/codes/tech-tags');
}

export async function fetchBusinessAreas(): Promise<CodeItem[]> {
  return api.get('/codes/business-areas');
}

/** 수집한 공고에 나온 면허 중 이름이나 코드에 keyword가 들어간 것 (최대 20개) */
export async function searchLicenses(keyword: string): Promise<LicenseCode[]> {
  return api.get('/codes/licenses', { params: { keyword } });
}
