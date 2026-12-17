"""HWP 5.0 본문 텍스트 추출.

hwp5(pyhwp)의 텍스트 변환은 표 내용을 빠뜨려서, 본문 레코드를 직접 읽는다.
표 안의 글도 문단 레코드로 저장되므로 문단 레코드만 순서대로 읽으면 함께 나온다.
"""

import struct
import zlib
from collections.abc import Generator, Iterator

import olefile

from app.extraction.constants import MAX_SECTION_BYTES
from app.extraction.exceptions import ExtractionError, ExtractionFailure

_FLAGS_OFFSET = 36
_COMPRESSED = 1 << 0
_PASSWORD = 1 << 1
_DISTRIBUTION = 1 << 2

_PARA_TEXT_TAG = 67
_EXTENDED_SIZE = 0xFFF

# 32 미만은 제어 문자다. 아래 문자는 1칸을 쓰고, 나머지(표, 그림, 탭 등)는 8칸을 쓴다.
_SINGLE_CONTROLS = {
    0: "",
    10: "\n",
    13: "\n",
    24: "-",
    25: "",
    26: "",
    27: "",
    28: "",
    29: "",
    30: " ",
    31: " ",
}
_WIDE_CONTROL_UNITS = 8
_TAB = 9


def read_hwp(data: bytes) -> Generator[str]:
    with olefile.OleFileIO(data) as ole:
        if not ole.exists("FileHeader"):
            raise ExtractionError(ExtractionFailure.UNSUPPORTED_FORMAT)
        (flags,) = struct.unpack_from("<I", ole.openstream("FileHeader").read(), _FLAGS_OFFSET)
        if flags & (_PASSWORD | _DISTRIBUTION):
            raise ExtractionError(ExtractionFailure.PROTECTED)

        section = 0
        while ole.exists(f"BodyText/Section{section}"):
            body = ole.openstream(f"BodyText/Section{section}").read()
            yield from _read_paragraphs(_inflate(body) if flags & _COMPRESSED else body)
            section += 1


def _inflate(data: bytes) -> bytes:
    inflater = zlib.decompressobj(-zlib.MAX_WBITS)
    body = inflater.decompress(data, MAX_SECTION_BYTES)
    if inflater.unconsumed_tail:
        raise ExtractionError(ExtractionFailure.TOO_LARGE)
    if not inflater.eof:
        raise ExtractionError(ExtractionFailure.CORRUPTED)
    return body


def _read_paragraphs(body: bytes) -> Iterator[str]:
    """레코드 헤더 4바이트는 태그 10비트, 깊이 10비트, 크기 12비트다."""
    position = 0
    while position + 4 <= len(body):
        (header,) = struct.unpack_from("<I", body, position)
        position += 4
        size = header >> 20
        if size == _EXTENDED_SIZE:
            (size,) = struct.unpack_from("<I", body, position)
            position += 4
        if header & 0x3FF == _PARA_TEXT_TAG:
            yield _decode_paragraph(body[position : position + size])
        position += size


def _decode_paragraph(record: bytes) -> str:
    text = bytearray()
    position = 0
    while position + 2 <= len(record):
        code = int.from_bytes(record[position : position + 2], "little")
        if code >= 32:
            text += record[position : position + 2]
        elif code in _SINGLE_CONTROLS:
            text += _SINGLE_CONTROLS[code].encode("utf-16-le")
        else:
            if code == _TAB:
                text += "\t".encode("utf-16-le")
            position += (_WIDE_CONTROL_UNITS - 1) * 2
        position += 2
    return text.decode("utf-16-le", errors="ignore")
