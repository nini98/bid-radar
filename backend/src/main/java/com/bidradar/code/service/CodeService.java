package com.bidradar.code.service;

import com.bidradar.code.dto.response.CodeResponse;
import com.bidradar.code.dto.response.LicenseCodeResponse;
import com.bidradar.code.repository.BusinessAreaRepository;
import com.bidradar.code.repository.LicenseCodeRepository;
import com.bidradar.code.repository.TechTagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CodeService {

    private static final Sort ID_ASC = Sort.by(Sort.Direction.ASC, "id");

    static final int LICENSE_SEARCH_LIMIT = 20;
    private static final int LICENSE_CODE_MAX_LENGTH = 20;
    private static final int LICENSE_NAME_MAX_LENGTH = 300;

    private final TechTagRepository techTagRepository;
    private final BusinessAreaRepository businessAreaRepository;
    private final LicenseCodeRepository licenseCodeRepository;
    private final CodeMapper codeMapper;

    public List<CodeResponse> getTechTags() {
        return techTagRepository.findAll(ID_ASC).stream()
                .map(codeMapper::toResponse)
                .toList();
    }

    public List<CodeResponse> getBusinessAreas() {
        return businessAreaRepository.findAll(ID_ASC).stream()
                .map(codeMapper::toResponse)
                .toList();
    }

    /** 이름이나 코드 일부로 면허를 찾는다. 빈 검색어면 아무것도 돌려주지 않는다 */
    public List<LicenseCodeResponse> searchLicenses(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        return licenseCodeRepository.search(escapeLike(keyword.trim()), PageRequest.of(0, LICENSE_SEARCH_LIMIT)).stream()
                .map(codeMapper::toResponse)
                .toList();
    }

    /**
     * 수집한 공고에 나온 면허를 후보 목록에 추가한다. 이미 있는 코드는 그대로 둔다.
     * 코드가 비었거나 너무 긴 값은 건너뛴다 (나라장터 응답 형식이 어긋난 행).
     */
    @Transactional
    public int registerLicenseCodes(Map<String, String> namesByCode) {
        int added = 0;
        for (Map.Entry<String, String> entry : namesByCode.entrySet()) {
            String code = entry.getKey();
            String name = entry.getValue();
            if (code == null || code.isBlank() || code.length() > LICENSE_CODE_MAX_LENGTH
                    || name == null || name.isBlank()) {
                continue;
            }
            added += licenseCodeRepository.insertIfAbsent(code, truncate(name, LICENSE_NAME_MAX_LENGTH));
        }
        return added;
    }

    private static String escapeLike(String keyword) {
        return keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
