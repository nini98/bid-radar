-- 첨부파일을 S3가 아니라 로컬 디렉토리에 저장하기로 해서 컬럼 이름을 바꾼다.
-- 값은 저장 루트 기준 상대 경로다 (예: {bidNoticeId}/{attachmentId}.hwp).
ALTER TABLE bid_attachments
    RENAME COLUMN s3_key TO storage_path;
