import io
import re
import zipfile
from collections.abc import Generator
from xml.etree import ElementTree

from app.extraction.constants import MAX_SECTION_BYTES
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
            if info.file_size > MAX_SECTION_BYTES:
                raise ExtractionError(ExtractionFailure.TOO_LARGE)
            root = ElementTree.fromstring(archive.read(info))
            # 표 안의 문단도 p 태그라 문서 순서대로 함께 나온다.
            for paragraph in root.iterfind(".//{*}p"):
                yield "".join(_inline_text(t) for t in paragraph.iterfind("{*}run/{*}t"))


def _is_encrypted(archive: zipfile.ZipFile, sections: list[zipfile.ZipInfo]) -> bool:
    if any(info.flag_bits & _ENCRYPTED_FLAG for info in sections):
        return True
    return _MANIFEST in archive.namelist() and b"encryption-data" in archive.read(_MANIFEST)


def _inline_text(element: ElementTree.Element) -> str:
    parts = [element.text or ""]
    for child in element:
        parts.append(_INLINE_TEXT.get(child.tag.rpartition("}")[2], ""))
        parts.append(_inline_text(child))
        parts.append(child.tail or "")
    return "".join(parts)
