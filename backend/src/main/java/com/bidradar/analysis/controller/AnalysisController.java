package com.bidradar.analysis.controller;

import com.bidradar.analysis.dto.response.AnalysisDetailResponse;
import com.bidradar.analysis.dto.response.AnalysisRequestResponse;
import com.bidradar.analysis.service.AnalysisQueryService;
import com.bidradar.analysis.service.AnalysisRequestService;
import com.bidradar.common.response.Response;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bids/{bidId}/analysis")
@RequiredArgsConstructor
public class AnalysisController {

    private final AnalysisRequestService analysisRequestService;
    private final AnalysisQueryService analysisQueryService;

    @PostMapping
    public Response<AnalysisRequestResponse> request(@PathVariable Long bidId) {
        return Response.success(analysisRequestService.request(bidId));
    }

    @GetMapping
    public Response<AnalysisDetailResponse> get(@PathVariable Long bidId) {
        return Response.success(analysisQueryService.get(bidId));
    }
}
