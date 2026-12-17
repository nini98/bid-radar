import io
import re
import zipfile
from collections.abc import Generator, Iterator
from xml.etree import ElementTree

from app.extraction.constants import MAX_ENTRY_BYTES
from app.extraction.exceptions import ExtractionError, ExtractionFailure

_SECTION_NAME = re.compile(r"Contents/section(\d+)\.xml")
_MANIFEST = "META-INF/manifest.xml"
_ENCRYPTED_FLAG = 0x1

# 글자 사이에 태그로 들어가는 공백과 줄바꿈
_INLINE_TEXT = {"lineBreak": "\n", "tab": "\t", "nbSpace": " ", "fwSpace": " ", "hyphen": "-"}


def read_hwpx(data: bytes) -> Generator[str]:
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        sections = [info for info in archive.infolist() if _SECTION_NAME.fullmatch(info.filename)]
        if not sections:
            raise ExtractionError(ExtractionFailure.UNSUPPORTED_FORMAT)
        if _is_encrypted(archive, sections):
            raise ExtractionError(ExtractionFailure.PROTECTED)

        sections.sort(key=lambda info: int(_SECTION_NAME.fullmatch(info.filename)[1]))
        for info in sections:
            yield "".join(_read_in_order(ElementTree.fromstring(_read_entry(archive, info))))


def _is_encrypted(archive: zipfile.ZipFile, sections: list[zipfile.ZipInfo]) -> bool:
    if any(info.flag_bits & _ENCRYPTED_FLAG for info in sections):
        return True
    return _MANIFEST in archive.namelist() and b"encryption-data" in _read_entry(
        archive, archive.getinfo(_MANIFEST)
    )


def _read_entry(archive: zipfile.ZipFile, info: zipfile.ZipInfo) -> bytes:
    if info.file_size > MAX_ENTRY_BYTES:
        raise ExtractionError(ExtractionFailure.TOO_LARGE)
    return archive.read(info)


def _read_in_order(element: ElementTree.Element) -> Iterator[str]:
    """표는 문단 안에 들어 있다. 표 앞의 글, 표, 표 뒤의 글 순서를 지키도록 태그 순서대로 읽는다."""
    name = _local_name(element)
    if name == "t":
        yield _inline_text(element)
        return
    if name == "p":
        yield "\n"
    for child in element:
        yield from _read_in_order(child)
    if name == "p":
        yield "\n"


def _inline_text(element: ElementTree.Element) -> str:
    parts = [element.text or ""]
    for child in element:
        parts.append(_INLINE_TEXT.get(_local_name(child), ""))
        parts.append(_inline_text(child))
        parts.append(child.tail or "")
    return "".join(parts)


def _local_name(element: ElementTree.Element) -> str:
    return element.tag.rpartition("}")[2]
