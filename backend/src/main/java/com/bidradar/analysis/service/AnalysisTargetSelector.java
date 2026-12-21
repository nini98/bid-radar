package com.bidradar.analysis.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.config.AttachmentProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 파일명으로 분석할 첨부파일을 고른다 (Notion 04 §8). */
@Component
@RequiredArgsConstructor
public class AnalysisTargetSelector {

    // 앞에 있을수록 우선순위가 높다. 이 단어가 있으면 제외 단어가 함께 있어도 분석한다.
    private static final List<List<String>> CORE_KEYWORDS = List.of(
            List.of("제안요청", "rfp"),
            List.of("과업", "규격서", "사양서", "시방서", "구매설명"),
            List.of("공고")
    );
    private static final int NOTICE_RANK = 2;
    private static final String EVALUATION_KEYWORD = "평가";
    private static final List<String> EXCLUDED_KEYWORDS = List.of("양식", "서식", "동의서", "별지", "내역서");

    private static final int EVALUATION_RANK = CORE_KEYWORDS.size();
    private static final int OTHER_RANK = EVALUATION_RANK + 1;

    private final AttachmentProperties properties;

    /**
     * 우선순위가 같으면 입력 순서를 유지한다. 공고문이 있으면 반드시 넣는다.
     * 참가 자격과 제출 마감 같은 탈락 조건이 공고문에 있어, 순위에 밀려 빠지면 안 된다.
     */
    public List<BidAttachment> select(List<BidAttachment> attachments) {
        List<Candidate> candidates = removeDuplicateDocuments(attachments);
        boolean hasRanked = candidates.stream().anyMatch(candidate -> candidate.rank() < OTHER_RANK);

        List<Candidate> ranked = candidates.stream()
                // 종류를 알 수 없는 문서는 다른 후보가 없을 때만 쓴다.
                .filter(candidate -> !hasRanked || candidate.rank() < OTHER_RANK)
                .sorted(Comparator.comparingInt(Candidate::rank))
                .toList();
        return limitKeepingNotice(ranked).stream().map(Candidate::attachment).toList();
    }

    /** 개수 제한에 밀린 공고문이 있으면, 고른 문서 중 순위가 가장 낮은 것을 공고문으로 바꾼다. */
    private List<Candidate> limitKeepingNotice(List<Candidate> ranked) {
        int limit = properties.maxFilesPerNotice();
        if (ranked.size() <= limit) return ranked;

        List<Candidate> selected = new ArrayList<>(ranked.subList(0, limit));
        if (selected.stream().noneMatch(Candidate::isNotice)) {
            ranked.stream().filter(Candidate::isNotice).findFirst()
                    .ifPresent(notice -> selected.set(limit - 1, notice));
        }
        return selected;
    }

    /** 이름이 같고 형식만 다른 파일은 같은 문서로 보고 하나만 남긴다. */
    private static List<Candidate> removeDuplicateDocuments(List<BidAttachment> attachments) {
        Map<String, Candidate> byName = new LinkedHashMap<>();
        for (BidAttachment attachment : attachments) {
            DocumentFormat format = DocumentFormat.from(attachment.getFileName()).orElse(null);
            if (format == null) continue;

            String name = normalizedName(attachment.getFileName(), format);
            int rank = rank(name);
            if (rank == OTHER_RANK && containsAny(name, EXCLUDED_KEYWORDS)) continue;

            byName.merge(name, new Candidate(attachment, format, rank),
                    (current, other) -> other.format().compareTo(current.format()) < 0 ? other : current);
        }
        return new ArrayList<>(byName.values());
    }

    private static int rank(String name) {
        for (int i = 0; i < CORE_KEYWORDS.size(); i++) {
            if (containsAny(name, CORE_KEYWORDS.get(i))) {
                return i;
            }
        }
        boolean isEvaluation = name.contains(EVALUATION_KEYWORD) && !containsAny(name, EXCLUDED_KEYWORDS);
        return isEvaluation ? EVALUATION_RANK : OTHER_RANK;
    }

    private static boolean containsAny(String name, List<String> keywords) {
        return keywords.stream().anyMatch(name::contains);
    }

    // macOS에서 만든 파일명은 한글 자모가 분리돼 있어(NFD) 합친 뒤 비교한다.
    private static String normalizedName(String fileName, DocumentFormat format) {
        String stripped = fileName.strip();
        String stem = stripped.substring(0, stripped.length() - format.extension().length() - 1);
        return Normalizer.normalize(stem, Normalizer.Form.NFC)
                .replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }

    private record Candidate(BidAttachment attachment, DocumentFormat format, int rank) {

        boolean isNotice() {
            return rank == NOTICE_RANK;
        }
    }
}
