from collections.abc import Generator
from threading import Lock

import pypdfium2
import pypdfium2.raw as pdfium_c

from app.extraction.exceptions import ExtractionError, ExtractionFailure

# PDFium은 여러 스레드에서 동시에 호출할 수 없다. 문서가 달라도 한 번에 하나씩 처리한다.
_pdfium_lock = Lock()


def read_pdf(data: bytes) -> Generator[str]:
    with _pdfium_lock:
        try:
            document = pypdfium2.PdfDocument(data)
        except pypdfium2.PdfiumError as e:
            if e.err_code == pdfium_c.FPDF_ERR_PASSWORD:
                raise ExtractionError(ExtractionFailure.PROTECTED) from e
            raise
        try:
            for index in range(len(document)):
                page = document[index]
                text_page = page.get_textpage()
                try:
                    yield text_page.get_text_range()
                finally:
                    text_page.close()
                    page.close()
        finally:
            document.close()
