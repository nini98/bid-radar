-- 회사 보유 면허 (EPIC-02-company-license).
-- license_codes: 수집한 공고의 면허제한에 나온 나라장터 면허(업종) 코드. 제한 면허와 그 허용 업종을 모두 담는다.
--   회사가 보유 면허를 고르는 후보 목록이며, 수집할 때마다 처음 보는 코드가 추가된다.
-- company_licenses: 회사가 고른 보유 면허. 업종 제한(IndustryRestrictionRule)은 코드로 비교한다.
CREATE TABLE license_codes (
    id         BIGSERIAL    NOT NULL,
    code       VARCHAR(20)  NOT NULL,
    name       VARCHAR(300) NOT NULL,
    created_at TIMESTAMP    NOT NULL,
    CONSTRAINT pk_license_codes PRIMARY KEY (id),
    CONSTRAINT uk_license_codes_code UNIQUE (code)
);

CREATE TABLE company_licenses (
    id              BIGSERIAL NOT NULL,
    company_id      BIGINT    NOT NULL,
    license_code_id BIGINT    NOT NULL,
    created_at      TIMESTAMP NOT NULL,
    CONSTRAINT pk_company_licenses PRIMARY KEY (id),
    CONSTRAINT uk_company_licenses_company_license UNIQUE (company_id, license_code_id),
    CONSTRAINT fk_company_licenses_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_company_licenses_license_code FOREIGN KEY (license_code_id) REFERENCES license_codes (id)
);

-- 이미 저장된 공고의 면허제한에서 후보 목록을 채운다. 같은 코드에 이름이 여럿이면 사전순으로 앞선 이름을 쓴다.
INSERT INTO license_codes (code, name, created_at)
SELECT code, MIN(LEFT(name, 300)), now()
FROM (
    SELECT l ->> 'code' AS code, l ->> 'name' AS name
    FROM bid_notices b,
         jsonb_array_elements(b.license_restrictions -> 'groups') g,
         jsonb_array_elements(g -> 'licenses') l
    UNION ALL
    SELECT i ->> 'code', i ->> 'name'
    FROM bid_notices b,
         jsonb_array_elements(b.license_restrictions -> 'groups') g,
         jsonb_array_elements(g -> 'licenses') l,
         jsonb_array_elements(l -> 'permittedIndustries') i
) codes
WHERE code IS NOT NULL AND code <> '' AND LENGTH(code) <= 20 AND name IS NOT NULL AND name <> ''
GROUP BY code;
