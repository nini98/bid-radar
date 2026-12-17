package com.bidradar.bid.infra;

/** 첨부파일 하나를 받지 못했음을 나타낸다. 호출자는 나머지 파일을 계속 처리할 수 있다. */
public class AttachmentDownloadException extends RuntimeException {

    public AttachmentDownloadException(String message) {
        super(message);
    }

    public AttachmentDownloadException(String message, Throwable cause) {
        super(message, cause);
    }
}
