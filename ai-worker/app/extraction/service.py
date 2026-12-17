import re
from collections.abc import Callable, Generator, Iterator
from contextlib import closing
from dataclasses import dataclass
from pathlib import Path

from app.extraction.exceptions import ExtractionError, ExtractionFailure
from app.extraction.hwp import read_hwp
from app.extraction.hwpx import read_hwpx
from app.extraction.pdf import read_pdf

# 스캔한 문서도 쪽 번호 같은 글자가 조금 나올 수 있다. 공백을 뺀 글자 수가 이보다 적으면 내용이 없다고 본다.
_MIN_TEXT_CHARS = 50
_PDF_HEADER_RANGE = 1024

# 줄바꿈과 탭을 뺀 제어 문자. PostgreSQL은 NUL이 든 문자열을 저장하지 못한다.
_CONTROL_CHARS = re.compile(r"[\x00-\x08\x0b-\x1f\x7f￾￿]")


@dataclass(frozen=True)
class ExtractedText:
    text: str
    is_truncated: bool


def extract_text(path: Path, max_chars: int) -> ExtractedText:
    """문서 앞에서부터 최대 max_chars자를 추출한다. 읽을 수 없으면 ExtractionError를 던진다."""
    data = path.read_bytes()
    read = _find_reader(data)
    try:
        # 상한에서 멈춰도 열어 둔 문서와 잠금을 바로 정리한다.
        with closing(read(data)) as chunks:
            extracted = _collect(chunks, max_chars)
    except ExtractionError:
        raise
    except Exception as e:
        # 깨진 파일은 라이브러리마다 다른 예외를 던지고 종류도 정해져 있지 않다. 원인은 __cause__로 남긴다.
        raise ExtractionError(ExtractionFailure.CORRUPTED) from e

    if len("".join(extracted.text.split())) < _MIN_TEXT_CHARS:
        raise ExtractionError(ExtractionFailure.NO_TEXT)
    return extracted


def _find_reader(data: bytes) -> Callable[[bytes], Generator[str]]:
    """확장자가 .hwpx인데 내용은 HWP인 파일이 있어 파일 내용으로 형식을 판별한다."""
    if b"%PDF-" in data[:_PDF_HEADER_RANGE]:
        return read_pdf
    if data.startswith(b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1"):
        return read_hwp
    if data.startswith(b"PK\x03\x04"):
        return read_hwpx
    raise ExtractionError(ExtractionFailure.UNSUPPORTED_FORMAT)


def _collect(chunks: Iterator[str], max_chars: int) -> ExtractedText:
    lines: list[str] = []
    length = 0
    for chunk in chunks:
        for raw_line in chunk.replace("\r\n", "\n").replace("\r", "\n").split("\n"):
            line = _CONTROL_CHARS.sub("", raw_line).strip()
            if not line:
                continue
            lines.append(line)
            length += len(line) + 1
            if length - 1 > max_chars:
                return ExtractedText("\n".join(lines)[:max_chars], is_truncated=True)
    return ExtractedText("\n".join(lines), is_truncated=False)
