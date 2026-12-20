package com.bidradar.match.service.rule;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class KeywordMatcherTest {

    @ParameterizedTest(name = "[{index}] \"{0}\"에 \"{1}\" → {2}")
    @DisplayName("영문 키워드는 단어 단위로, 한글 키워드는 포함 여부로 비교하고 대소문자는 구분하지 않는다")
    @CsvSource(delimiter = '|', value = {
            // 영문 키워드 뒤에 한글이 붙거나 띄어 쓰면 일치
            "AI기반 플랫폼 구축           | AI           | true",
            "생성형 AI 구축               | AI           | true",
            "물류AI 피킹 로봇 구매        | AI           | true",
            // 다른 영문 단어의 일부면 불일치
            "KAIST 축제 운영 대행         | AI           | false",
            "AIDT 교육자료 개발           | AI           | false",
            "MAIN 서버 교체               | AI           | false",
            // 대소문자 무시
            "JAVA 기반 시스템 고도화      | Java         | true",
            "aws 이전 용역                | AWS          | true",
            // 공백·기호가 든 키워드
            "Spring Boot 기반 시스템 구축 | Spring Boot  | true",
            "Node.js 서버 개발            | Node.js      | true",
            // 한글 키워드는 포함 여부
            "스마트팩토리구축 사업        | 스마트팩토리 | true",
            "공공SI 사업                  | 공공SI       | true",
            // 알려진 한계: 기호로 둘러싸인 다른 뜻의 같은 단어는 구분하지 못한다
            "기상관측장비(AWS) 유지관리   | AWS          | true",
            "행사 대행 용역               | Spring       | false",
    })
    void 단어_단위_비교(String text, String keyword, boolean expected) {
        assertThat(KeywordMatcher.contains(text, keyword)).isEqualTo(expected);
    }
}
