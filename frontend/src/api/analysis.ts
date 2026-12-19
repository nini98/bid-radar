import api from '../lib/axios';
import type { AnalysisDetail, AnalysisRequestResult } from '../types/analysis';

export async function fetchBidAnalysis(bidId: number): Promise<AnalysisDetail> {
  return api.get(`/bids/${bidId}/analysis`);
}

export async function requestBidAnalysis(bidId: number): Promise<AnalysisRequestResult> {
  return api.post(`/bids/${bidId}/analysis`);
}
