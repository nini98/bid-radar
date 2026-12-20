package com.bidradar.bid.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.bid.infra.dto.G2bLicenseLimitItem;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.infra.dto.G2bRegionRestrictionItem;
import com.bidradar.common.region.RegionNames;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class G2bNoticeMapper {

    private static final String CANCELED_NOTICE_KIND = "취소공고";
    private static final Pattern BRACKETED = Pattern.compile("\\[([^\\[\\]]*)]");
    private static final DateTimeFormatter DT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DT_SHORT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ObjectMapper objectMapper;

    public BidNoticeCreateCommand toCommand(G2bNoticeItem item) {
        return new BidNoticeCreateCommand(
                item.bidNtceNo(),
                "G2B",
                truncate(item.bidNtceNm(), 500),
                truncate(item.ntceInsttNm(), 200),
                parseAmount(item.bdgtAmt()),
                truncate(item.cnstrtsiteRgnNm(), 100),
                truncate(item.bidMethdNm(), 50),
                truncate(item.cntrctCnclsMthdNm(), 50),
                truncate(item.indstrytyLmtYn(), 100),
                item.bidNtceDtlUrl(),
                parseDateTime(item.bidNtceDt()),
                parseDateTime(item.bidQlfctRgstDt()),
                parseDateTime(item.bidClseDt()),
                parseDateTime(item.opengDt()),
                toJson(item),
                resolveQualificationSummary(item),
                parseOrder(item.bidNtceOrd()),
                CANCELED_NOTICE_KIND.equals(item.ntceKindNm() == null ? null : item.ntceKindNm().trim())
        );
    }

    /**
     * 건설(mainCnsttyNm)/용역(pubPrcrmntClsfcNm)/물품(dtilPrdctClsfcNoNm) 목록 API는
     * 서로 다른 분류 필드를 응답에 담아 보내고, 자기 유형이 아닌 필드는 응답 자체에 없어
     * 자동으로 null이 된다. 어떤 오퍼레이션에서 온 아이템인지 별도로 추적하지 않고도
     * 이 중 채워진 값 하나를 그대로 채택한다.
     */
    private String resolveQualificationSummary(G2bNoticeItem item) {
        String[] candidates = {item.mainCnsttyNm(), item.pubPrcrmntClsfcNm(), item.dtilPrdctClsfcNoNm()};
        String resolved = null;
        int nonNullCount = 0;
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                nonNullCount++;
                if (resolved == null) resolved = candidate;
            }
        }
        if (nonNullCount > 1) {
            log.warn("공고 분류 필드가 2개 이상 동시에 존재: bidNtceNo={}, mainCnsttyNm={}, pubPrcrmntClsfcNm={}, dtilPrdctClsfcNoNm={}",
                    item.bidNtceNo(), item.mainCnsttyNm(), item.pubPrcrmntClsfcNm(), item.dtilPrdctClsfcNoNm());
        }
        return resolved;
    }

    /**
     * 참가가능지역 행을 공고번호 → 차수 → 지역 목록(", "로 이어 붙인 값)으로 모은다. 지역은 제한순번 순서로 중복 없이 둔다.
     * 어느 차수를 쓸지는 공고 목록의 최신 차수로 정한다. 제한이 풀린 차수는 지역 행에 나타나지 않기 때문이다.
     */
    public Map<String, Map<Integer, String>> toRegionRestrictions(List<G2bRegionRestrictionItem> rows) {
        Map<String, Map<Integer, List<G2bRegionRestrictionItem>>> grouped = rows.stream()
                .filter(row -> row.bidNtceNo() != null && row.prtcptPsblRgnNm() != null && !row.prtcptPsblRgnNm().isBlank())
                .collect(Collectors.groupingBy(G2bRegionRestrictionItem::bidNtceNo,
                        Collectors.groupingBy(row -> parseOrder(row.bidNtceOrd()))));

        Map<String, Map<Integer, String>> result = new HashMap<>();
        grouped.forEach((noticeNo, byOrder) -> {
            Map<Integer, String> joined = new HashMap<>();
            byOrder.forEach((ord, orderRows) -> joined.put(ord, RegionNames.join(orderRows.stream()
                    .sorted(Comparator.comparingInt(row -> parseOrder(row.lmtSno())))
                    .map(row -> row.prtcptPsblRgnNm().trim())
                    .distinct()
                    .toList())));
            result.put(noticeNo, joined);
        });
        return result;
    }

    /**
     * 면허제한 행을 공고번호 → 차수 → 면허제한으로 모은다. 그룹은 제한그룹번호 순, 그룹 안의 면허는 제한순번 순이다.
     * 어느 차수를 쓸지는 참가가능지역과 같이 공고 목록의 최신 차수로 정한다.
     */
    public Map<String, Map<Integer, LicenseRestrictions>> toLicenseRestrictions(List<G2bLicenseLimitItem> rows) {
        Map<String, Map<Integer, List<G2bLicenseLimitItem>>> grouped = rows.stream()
                .filter(row -> row.bidNtceNo() != null && row.lcnsLmtNm() != null && !row.lcnsLmtNm().isBlank())
                .collect(Collectors.groupingBy(G2bLicenseLimitItem::bidNtceNo,
                        Collectors.groupingBy(row -> parseOrder(row.bidNtceOrd()))));

        Map<String, Map<Integer, LicenseRestrictions>> result = new HashMap<>();
        grouped.forEach((noticeNo, byOrder) -> {
            Map<Integer, LicenseRestrictions> restrictions = new HashMap<>();
            byOrder.forEach((ord, orderRows) -> restrictions.put(ord, toLicenseRestrictionsOfOrder(orderRows)));
            result.put(noticeNo, restrictions);
        });
        return result;
    }

    private static LicenseRestrictions toLicenseRestrictionsOfOrder(List<G2bLicenseLimitItem> rows) {
        Map<Integer, List<G2bLicenseLimitItem>> byGroup = rows.stream()
                .collect(Collectors.groupingBy(row -> parseOrder(row.lmtGrpNo()), TreeMap::new, Collectors.toList()));

        List<LicenseRestrictions.Group> groups = new ArrayList<>();
        byGroup.forEach((groupNo, groupRows) -> groups.add(new LicenseRestrictions.Group(groupNo, groupRows.stream()
                .sorted(Comparator.comparingInt(row -> parseOrder(row.lmtSno())))
                .map(G2bNoticeMapper::toLicense)
                .distinct()
                .toList())));
        return new LicenseRestrictions(groups);
    }

    private static LicenseRestrictions.License toLicense(G2bLicenseLimitItem row) {
        LicenseRestrictions.Industry license = parseNameCode(row.lcnsLmtNm());
        List<LicenseRestrictions.Industry> permitted = bracketed(row.permsnIndstrytyList()).stream()
                .map(G2bNoticeMapper::parseNameCode)
                .toList();
        return new LicenseRestrictions.License(license.code(), license.name(), permitted,
                parseMainFields(row.indstrytyMfrcFldList()));
    }

    /** "이름/코드"를 나눈다. 이름에 "/"가 있을 수 있어 마지막 "/"를 기준으로 한다 */
    private static LicenseRestrictions.Industry parseNameCode(String value) {
        String trimmed = value.trim();
        int slash = trimmed.lastIndexOf('/');
        if (slash < 0) return new LicenseRestrictions.Industry(null, trimmed);
        String code = trimmed.substring(slash + 1).trim();
        return new LicenseRestrictions.Industry(code.isEmpty() ? null : code, trimmed.substring(0, slash).trim());
    }

    /** "[1^포장공사^토공사],[2^조경공사]" → [[포장공사, 토공사], [조경공사]]. 맨 앞은 주력분야 그룹 순번이라 뺀다 */
    private static List<List<String>> parseMainFields(String value) {
        return bracketed(value).stream()
                .map(entry -> Arrays.stream(entry.split("\\^"))
                        .skip(1)
                        .map(String::trim)
                        .filter(field -> !field.isEmpty())
                        .toList())
                .filter(fields -> !fields.isEmpty())
                .toList();
    }

    private static List<String> bracketed(String value) {
        if (value == null || value.isBlank()) return List.of();
        List<String> entries = new ArrayList<>();
        Matcher matcher = BRACKETED.matcher(value);
        while (matcher.find()) {
            String entry = matcher.group(1).trim();
            if (!entry.isEmpty()) entries.add(entry);
        }
        return entries;
    }

    /** 차수·순번 문자열("000", "1")을 숫자로 바꾼다. 비어 있거나 숫자가 아니면 0 */
    public static int parseOrder(String s) {
        if (s == null || s.isBlank()) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 저장할 첨부가 있는 행인지 (주소와 파일명이 모두 있는 첨부가 하나라도 있음) */
    public boolean hasAttachments(G2bNoticeItem item) {
        return !toAttachments(item, null).isEmpty();
    }

    public List<BidAttachment> toAttachments(G2bNoticeItem item, BidNotice notice) {
        String[] urls = {
                item.ntceSpecDocUrl1(), item.ntceSpecDocUrl2(), item.ntceSpecDocUrl3(),
                item.ntceSpecDocUrl4(), item.ntceSpecDocUrl5(), item.ntceSpecDocUrl6(),
                item.ntceSpecDocUrl7(), item.ntceSpecDocUrl8(), item.ntceSpecDocUrl9(),
                item.ntceSpecDocUrl10()
        };
        String[] names = {
                item.ntceSpecFileNm1(), item.ntceSpecFileNm2(), item.ntceSpecFileNm3(),
                item.ntceSpecFileNm4(), item.ntceSpecFileNm5(), item.ntceSpecFileNm6(),
                item.ntceSpecFileNm7(), item.ntceSpecFileNm8(), item.ntceSpecFileNm9(),
                item.ntceSpecFileNm10()
        };

        List<BidAttachment> result = new ArrayList<>();
        for (int i = 0; i < urls.length; i++) {
            if (urls[i] != null && !urls[i].isBlank() && names[i] != null && !names[i].isBlank()) {
                result.add(BidAttachment.create(notice, names[i], urls[i]));
            }
        }
        return result;
    }

    private static String truncate(String s, int maxLength) {
        if (s == null) return null;
        return s.length() <= maxLength ? s : s.substring(0, maxLength);
    }

    private static Long parseAmount(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static LocalDateTime parseDateTime(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDateTime.parse(s.trim(), DT_FORMAT);
        } catch (DateTimeParseException e) {
            try {
                return LocalDateTime.parse(s.trim(), DT_SHORT_FORMAT);
            } catch (DateTimeParseException e2) {
                return null;
            }
        }
    }

    private String toJson(G2bNoticeItem item) {
        try {
            return objectMapper.writeValueAsString(item);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
