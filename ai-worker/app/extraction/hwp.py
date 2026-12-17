"""HWP 5.0 본문 텍스트 추출.

hwp5(pyhwp)의 텍스트 변환은 표 내용을 빠뜨려서, 본문 레코드를 직접 읽는다.
표 안의 글도 문단 레코드로 저장되지만 표를 담은 문단의 글 뒤에 온다.
그래서 글을 표 위치에서 나눠 두고, 표 내용을 읽은 다음 나머지를 잇는다.
"""

import struct
import zlib
from collections.abc import Generator, Iterator
from dataclasses import dataclass

import olefile

from app.extraction.constants import MAX_SECTION_BYTES
from app.extraction.exceptions import ExtractionError, ExtractionFailure

_FLAGS_OFFSET = 36
_COMPRESSED = 1 << 0
_PASSWORD = 1 << 1
_DISTRIBUTION = 1 << 2

_PARA_HEADER_TAG = 66
_PARA_TEXT_TAG = 67
_CONTROL_HEADER_TAG = 71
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
# 표, 그림, 각주처럼 내용이 별도 레코드(_CONTROL_HEADER_TAG)로 이어지는 문자
_OBJECT_CONTROLS = {1, 2, 3, 11, 12, 14, 15, 16, 17, 18, 21, 22, 23}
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
            yield "".join(_read_in_order(_inflate(body) if flags & _COMPRESSED else body))
            section += 1


def _inflate(data: bytes) -> bytes:
    inflater = zlib.decompressobj(-zlib.MAX_WBITS)
    body = inflater.decompress(data, MAX_SECTION_BYTES)
    if inflater.unconsumed_tail:
        raise ExtractionError(ExtractionFailure.TOO_LARGE)
    if not inflater.eof:
        raise ExtractionError(ExtractionFailure.CORRUPTED)
    return body


def _read_in_order(body: bytes) -> Iterator[str]:
    open_paragraphs: list[_OpenParagraph] = []
    for tag, level, record in _read_records(body):
        if tag == _PARA_HEADER_TAG:
            yield from _close_paragraphs(open_paragraphs, deeper_than=level)
        elif tag == _PARA_TEXT_TAG:
            yield from _close_paragraphs(open_paragraphs, deeper_than=level - 1)
            before_object, *rest = _split_at_objects(record)
            yield "\n" + before_object
            open_paragraphs.append(_OpenParagraph(level, rest))
        elif tag == _CONTROL_HEADER_TAG:
            yield from _close_paragraphs(open_paragraphs, deeper_than=level)
            if open_paragraphs and open_paragraphs[-1].level == level:
                yield open_paragraphs[-1].start_object()
    yield from _close_paragraphs(open_paragraphs, deeper_than=-1)


@dataclass
class _OpenParagraph:
    """아직 내보내지 않은 글이 남은 문단. rest[i]는 i번째 개체 바로 뒤의 글이다."""

    level: int
    rest: list[str]
    started_objects: int = 0

    def start_object(self) -> str:
        """다음 개체가 시작되면 앞 개체와의 사이에 있는 글을 돌려준다."""
        self.started_objects += 1
        if self.started_objects == 1 or not self.rest:
            return ""
        return self.rest.pop(0)


def _close_paragraphs(open_paragraphs: list[_OpenParagraph], deeper_than: int) -> Iterator[str]:
    while open_paragraphs and open_paragraphs[-1].level > deeper_than:
        yield "".join(open_paragraphs.pop().rest) + "\n"


def _read_records(body: bytes) -> Iterator[tuple[int, int, bytes]]:
    """(태그, 깊이, 내용)을 순서대로 읽는다. 헤더 4바이트는 태그 10비트, 깊이 10비트, 크기 12비트다."""
    position = 0
    while position + 4 <= len(body):
        (header,) = struct.unpack_from("<I", body, position)
        position += 4
        size = header >> 20
        if size == _EXTENDED_SIZE:
            (size,) = struct.unpack_from("<I", body, position)
            position += 4
        yield header & 0x3FF, header >> 10 & 0x3FF, body[position : position + size]
        position += size


def _split_at_objects(record: bytes) -> list[str]:
    parts = [bytearray()]
    position = 0
    while position + 2 <= len(record):
        code = int.from_bytes(record[position : position + 2], "little")
        if code >= 32:
            parts[-1] += record[position : position + 2]
        elif code in _SINGLE_CONTROLS:
            parts[-1] += _SINGLE_CONTROLS[code].encode("utf-16-le")
        else:
            if code == _TAB:
                parts[-1] += "\t".encode("utf-16-le")
            elif code in _OBJECT_CONTROLS:
                parts.append(bytearray())
            position += (_WIDE_CONTROL_UNITS - 1) * 2
        position += 2
    return [part.decode("utf-16-le", errors="ignore") for part in parts]
