package com.bidradar.bid.infra;

/** 나라장터 응답을 끝까지 받지 못했을 때. 일부만 받은 결과를 쓰면 안 되는 조회에서 던진다 */
public class G2bApiException extends RuntimeException {

    public G2bApiException(String message) {
        super(message);
    }

    public G2bApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
