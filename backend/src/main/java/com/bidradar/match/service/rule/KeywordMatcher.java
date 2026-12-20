package com.bidradar.match.service.rule;

import java.util.Locale;

/**
 * 공고 텍스트에 키워드(기술 태그, 사업 분야)가 들어 있는지 본다. 대소문자는 구분하지 않는다.
 * 키워드 끝이 영문·숫자면 그쪽은 단어 경계가 있어야 일치로 본다 ("AI"는 "AI기반"에는 일치하지만 "KAIST"에는 아니다).
 * 한글로 끝나는 쪽은 지금처럼 포함 여부만 본다 ("스마트팩토리"는 "스마트팩토리구축"에 일치).
 */
final class KeywordMatcher {

    private KeywordMatcher() {
    }

    static boolean contains(String text, String keyword) {
        if (text == null || keyword == null || keyword.isBlank()) {
            return false;
        }
        String haystack = text.toLowerCase(Locale.ROOT);
        String needle = keyword.trim().toLowerCase(Locale.ROOT);
        boolean checkStart = isAsciiAlphanumeric(needle.charAt(0));
        boolean checkEnd = isAsciiAlphanumeric(needle.charAt(needle.length() - 1));

        for (int from = haystack.indexOf(needle); from >= 0; from = haystack.indexOf(needle, from + 1)) {
            int end = from + needle.length();
            boolean startOk = !checkStart || from == 0 || !isAsciiAlphanumeric(haystack.charAt(from - 1));
            boolean endOk = !checkEnd || end == haystack.length() || !isAsciiAlphanumeric(haystack.charAt(end));
            if (startOk && endOk) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAsciiAlphanumeric(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }
}
