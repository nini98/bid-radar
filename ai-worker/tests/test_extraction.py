import io
import struct
import zipfile
import zlib
from pathlib import Path

import pytest

from app.extraction import hwp, hwpx
from app.extraction.exceptions import ExtractionError, ExtractionFailure
from app.extraction.service import extract_text

_LIMIT = 80_000
_BODY = "입찰 참가자격은 소프트웨어사업자로 등록한 업체입니다. " * 4
_SECTOR = 512


def _pdf(text: str, trailer: str = "") -> bytes:
    stream = f"BT /F1 12 Tf 20 100 Td ({text}) Tj ET"
    return (
        "%PDF-1.4\n"
        "1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
        "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
        "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 2000 200]/Contents 4 0 R"
        "/Resources<</Font<</F1 5 0 R>>>>>>endobj\n"
        f"4 0 obj<</Length {len(stream)}>>stream\n{stream}\nendstream endobj\n"
        "5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\n"
        f"trailer<</Root 1 0 R/Size 6{trailer}>>\n%%EOF"
    ).encode("ascii")


def _ole(streams: dict[str, bytes]) -> bytes:
    """첫 스트림은 최상위에, 나머지는 BodyText 폴더에 둔 최소 OLE 파일을 만든다."""
    end, free, fat_mark, none = 0xFFFFFFFE, 0xFFFFFFFF, 0xFFFFFFFD, 0xFFFFFFFF
    fat = [fat_mark]
    body = b""

    def add(data: bytes) -> int:
        nonlocal body
        start = len(fat)
        count = -(-len(data) // _SECTOR)
        fat.extend([*range(start + 1, start + count), end])
        body += data.ljust(count * _SECTOR, b"\0")
        return start

    def entry(name: str, kind: int, right: int, child: int, start: int, size: int) -> bytes:
        raw = (name + "\0").encode("utf-16-le")
        head = raw.ljust(64, b"\0") + struct.pack("<HBBIII", len(raw), kind, 1, none, right, child)
        return head + bytes(36) + struct.pack("<IQ", start, size)

    # 4096바이트보다 작은 스트림은 저장 방식이 달라서, 뒤를 0으로 채워 크기를 맞춘다.
    placed = [(name, add(data.ljust(4096, b"\0")), max(len(data), 4096)) for name, data in streams.items()]
    (first_name, first_start, first_size), *sections = placed
    entries = [
        entry("Root Entry", 5, none, 1, end, 0),
        entry(first_name, 2, 2, none, first_start, first_size),
        entry("BodyText", 1, none, 3 if sections else none, 0, 0),
    ]
    for i, (name, start, size) in enumerate(sections):
        right = 4 + i if i + 1 < len(sections) else none
        entries.append(entry(name, 2, right, none, start, size))
    directory_start = add(b"".join(entries))

    header = b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1" + bytes(16)
    header += struct.pack("<HHHHH6x", 0x3E, 3, 0xFFFE, 9, 6)
    header += struct.pack("<IIIIIIIII", 0, 1, directory_start, 0, 4096, end, 0, end, 0)
    header += struct.pack("<I", 0) + struct.pack("<I", free) * 108
    fat += [free] * (_SECTOR // 4 - len(fat))
    return header + struct.pack(f"<{_SECTOR // 4}I", *fat) + body


def _record(tag: int, level: int, data: bytes) -> bytes:
    if len(data) < 0xFFF:
        return struct.pack("<I", tag | level << 10 | len(data) << 20) + data
    return struct.pack("<II", tag | level << 10 | 0xFFF << 20, len(data)) + data


def _paragraph(text: str, level: int = 0) -> bytes:
    """text의 {11}은 표, {3}은 필드 위치다."""
    data = text.encode("utf-16-le")
    for code in (3, 11):
        control = struct.pack("<H", code) + bytes(12) + struct.pack("<H", code)
        data = data.replace(f"{{{code}}}".encode("utf-16-le"), control)
    return _record(66, level, b"") + _record(67, level + 1, data)


def _hwp(*sections: bytes, flags: int = 1) -> bytes:
    header = b"HWP Document File".ljust(36, b"\0") + struct.pack("<I", flags)
    streams = {"FileHeader": header}
    for i, section in enumerate(sections):
        deflate = zlib.compressobj(wbits=-zlib.MAX_WBITS)
        streams[f"Section{i}"] = deflate.compress(section) + deflate.flush() if flags & 1 else section
    return _ole(streams)


def _hwpx(sections: dict[str, str], extra: dict[str, str] | None = None) -> bytes:
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, content in sections.items():
            archive.writestr(
                f"Contents/{name}.xml", f'<s:sec xmlns:s="urn:s" xmlns:p="urn:p">{content}</s:sec>'
            )
        for name, content in (extra or {}).items():
            archive.writestr(name, content)
    return buffer.getvalue()


def _p(content: str) -> str:
    return f"<p:p><p:run><p:t>{content}</p:t></p:run></p:p>"


def _extract(tmp_path: Path, data: bytes, name: str = "doc", max_chars: int = _LIMIT):
    path = tmp_path / name
    path.write_bytes(data)
    return extract_text(path, max_chars)


def _failure(tmp_path: Path, data: bytes) -> ExtractionFailure:
    with pytest.raises(ExtractionError) as exc_info:
        _extract(tmp_path, data)
    return exc_info.value.failure


def test_pdf_returns_text(tmp_path):
    text = "Qualification: registered software company. " * 3

    result = _extract(tmp_path, _pdf(text))

    assert result.text == text.strip()
    assert not result.is_truncated


def test_hwp_returns_text_including_table_and_sections_in_order(tmp_path):
    def table(*cells: str, level: int = 1) -> bytes:
        return _record(71, level, b" lbt") + b"".join(_paragraph(cell, level + 1) for cell in cells)

    first = _paragraph("표 앞{11}사이{11}표 뒤\r")
    first += table("셀 1\r", "셀 2 앞{11}셀 2 뒤\r") + table("안쪽 표\r", level=3) + table("셀 3\r")
    first += _paragraph("필드는 {3}줄을 나누지 않는다\r") + _record(71, 1, b"klh%")
    # 크기가 4095바이트 이상이면 레코드 헤더 형식이 달라진다
    long_text = "가" * 3000

    result = _extract(tmp_path, _hwp(first, _paragraph(long_text)))

    assert result.text.split("\n") == [
        "표 앞",
        "셀 1",
        "셀 2 앞",
        "안쪽 표",
        "셀 2 뒤",
        "사이",
        "셀 3",
        "표 뒤",
        "필드는 줄을 나누지 않는다",
        long_text,
    ]


def test_hwpx_returns_text_including_table_and_sections_in_order(tmp_path):
    table = f"<p:tbl>{_p('셀 1')}{_p('셀 2')}</p:tbl>"
    sections = {
        "section10": _p("마지막"),
        "section2": _p("둘째<p:lineBreak/>줄"),
        "section0": _p(_BODY) + f"<p:p><p:run><p:t>표 앞</p:t>{table}<p:t>표 뒤</p:t></p:run></p:p>",
    }

    result = _extract(tmp_path, _hwpx(sections))

    assert result.text.split("\n") == [
        _BODY.strip(),
        "표 앞",
        "셀 1",
        "셀 2",
        "표 뒤",
        "둘째",
        "줄",
        "마지막",
    ]


def test_hwp_content_with_hwpx_extension_is_read_as_hwp(tmp_path):
    data = _hwp(_paragraph(_BODY))

    assert _extract(tmp_path, data, name="notice.hwpx").text == _BODY.strip()


@pytest.mark.parametrize(("max_chars", "truncated"), [(100, False), (99, True)])
def test_text_is_truncated_only_when_over_limit(tmp_path, max_chars, truncated):
    data = _hwpx({"section0": _p("가" * 50) + _p("나" * 49)})

    result = _extract(tmp_path, data, max_chars=max_chars)

    assert len(result.text) == max_chars
    assert result.is_truncated is truncated


def test_control_chars_and_blank_lines_are_removed(tmp_path):
    raw = f"{_BODY}\x00\x18끝\n\n  \n다음\r"

    result = _extract(tmp_path, _hwp(_paragraph(raw)))

    assert result.text == f"{_BODY}-끝\n다음"


_PDF_ENCRYPT = (
    f"/ID[<{'00' * 16}><{'00' * 16}>]/Encrypt<</Filter/Standard/V 1/R 2/P -4/O<{'00' * 32}>/U<{'11' * 32}>>>"
)


@pytest.mark.parametrize(
    ("data", "expected"),
    [
        (b"plain text", ExtractionFailure.UNSUPPORTED_FORMAT),
        (b"", ExtractionFailure.UNSUPPORTED_FORMAT),
        (_hwpx({}, {"word/document.xml": "<d/>"}), ExtractionFailure.UNSUPPORTED_FORMAT),
        (_ole({"WordDocument": b"doc"}), ExtractionFailure.UNSUPPORTED_FORMAT),
        (_pdf("secret", _PDF_ENCRYPT), ExtractionFailure.PROTECTED),
        (_hwp(flags=0b011), ExtractionFailure.PROTECTED),
        (_hwp(flags=0b101), ExtractionFailure.PROTECTED),
        (
            _hwpx({"section0": _p(_BODY)}, {"META-INF/manifest.xml": "<encryption-data/>"}),
            ExtractionFailure.PROTECTED,
        ),
        (b"%PDF-1.4 broken", ExtractionFailure.CORRUPTED),
        (_hwpx({"section0": _p(_BODY)})[:200], ExtractionFailure.CORRUPTED),
        (_hwp(_paragraph(_BODY))[:600], ExtractionFailure.CORRUPTED),
        (_pdf(""), ExtractionFailure.NO_TEXT),
    ],
    ids=[
        "text",
        "empty",
        "docx",
        "doc",
        "pdf-password",
        "hwp-password",
        "hwp-distribution",
        "hwpx-password",
        "pdf-broken",
        "hwpx-cut",
        "hwp-cut",
        "pdf-scanned",
    ],
)
def test_unreadable_file_raises_reason(tmp_path, data, expected):
    assert _failure(tmp_path, data) is expected


@pytest.mark.parametrize(
    ("module", "data"),
    [
        (hwp, _hwp(_paragraph("가" * 1000))),
        (hwpx, _hwpx({"section0": _p("가" * 1000)})),
        (hwpx, _hwpx({"section0": _p("가")}, {"META-INF/manifest.xml": " " * 2000})),
    ],
    ids=["hwp-section", "hwpx-section", "hwpx-manifest"],
)
def test_entry_over_size_limit_is_rejected(tmp_path, monkeypatch, module, data):
    monkeypatch.setattr(module, "MAX_ENTRY_BYTES", 1000)

    assert _failure(tmp_path, data) is ExtractionFailure.TOO_LARGE


def test_pdf_can_be_read_again_after_truncation(tmp_path):
    """상한에서 멈춰도 PDFium 잠금이 풀려 다음 문서를 읽을 수 있어야 한다."""
    data = _pdf("Qualification " * 10)

    assert _extract(tmp_path, data, max_chars=60).is_truncated
    assert not _extract(tmp_path, data).is_truncated
