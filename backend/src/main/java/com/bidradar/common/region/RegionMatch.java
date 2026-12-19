package com.bidradar.common.region;

public enum RegionMatch {
    /** 같은 지역이거나 회사 소재지가 그 지역 안에 있다 */
    MATCH,
    /** 같은 시·도지만 제한은 시·군·구 단위이고 회사 소재지는 시·도까지만 있어 판단할 수 없다 */
    UNKNOWN_DISTRICT,
    /** 다른 지역 */
    MISMATCH
}
