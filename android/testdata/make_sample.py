"""Builds real spreadsheet files for testing the USFT viewer on a device.

No third-party libraries: the xlsx and ods are written as the zip+XML containers they are.
Run: python3 android/testdata/make_sample.py <outdir>
"""
import sys
import zipfile
from xml.sax.saxutils import escape

HEADER = ["#", "Section", "Open (click)", "What's inside", "Entries (live)"]
LONG = (
    "13 flagship brands, foldables & flips, plus every budget line. "
    "This cell is deliberately long so a truncated reader shows it cut off: "
    "Samsung Galaxy S, Galaxy Z Fold, Galaxy Z Flip, Pixel, OnePlus, Xiaomi, "
    "Redmi, Poco, Motorola, Nothing, Asus, Honor, Oppo, Vivo, Realme, Sony, "
    "iPhone, and the carrier variants of each. " * 6
)

ROWS = [
    HEADER,
    ["1", "Phones", "Phone Summary", "13 flagship brands, foldables & flips, plus every budget line", "483"],
    ["2", "Phones", "Foldables & Flips", "Brand tabs (Samsung, Pixel) and the fold prices", "96"],
    ["3", "Phones", "Budget lines", "Everything under $300 in one table", LONG],
    ["4", "Consoles", "Consoles", "PlayStation, Xbox, Switch and the handhelds", "41"],
    ["5", "GTA", "GTA VI tracker", "Price, platforms and the countdown", "12"],
]


def col_letter(index):
    name = ""
    while True:
        name = chr(ord("A") + index % 26) + name
        index = index // 26 - 1
        if index < 0:
            return name


def build_rows(sheet_rows, start_id=1):
    out = []
    for r, row in enumerate(sheet_rows, start=1):
        cells = []
        for c, value in enumerate(row):
            ref = f"{col_letter(c)}{r}"
            cells.append(
                f'<c r="{ref}" t="inlineStr"><is><t xml:space="preserve">{escape(str(value))}</t></is></c>'
            )
        out.append(f'<row r="{r}">{"".join(cells)}</row>')
    return "".join(out)


def make_xlsx(path):
    # A second, wide sheet: 40 columns x 60 rows so the grid has to scroll sideways.
    wide_rows = [["C%d" % (i + 1) for i in range(40)]]
    for r in range(59):
        wide_rows.append([f"r{r + 2}c{c + 1}" for c in range(40)])

    def sheet_xml(rows):
        return (
            '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
            '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
            f'<sheetData>{build_rows(rows)}</sheetData></worksheet>'
        )

    workbook = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        '<sheets><sheet name="UStats" sheetId="1" r:id="rId1"/>'
        '<sheet name="Wide" sheetId="2" r:id="rId2"/></sheets></workbook>'
    )
    rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
        'relationships/worksheet" Target="worksheets/sheet1.xml"/>'
        '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
        'relationships/worksheet" Target="worksheets/sheet2.xml"/></Relationships>'
    )
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-'
        'officedocument.spreadsheetml.sheet.main+xml"/>'
        '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-'
        'officedocument.spreadsheetml.worksheet+xml"/>'
        '<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-'
        'officedocument.spreadsheetml.worksheet+xml"/></Types>'
    )
    root_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
        'relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>'
    )
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml", content_types)
        z.writestr("_rels/.rels", root_rels)
        z.writestr("xl/workbook.xml", workbook)
        z.writestr("xl/_rels/workbook.xml.rels", rels)
        z.writestr("xl/worksheets/sheet1.xml", sheet_xml(ROWS))
        z.writestr("xl/worksheets/sheet2.xml", sheet_xml(wide_rows))


def make_ods(path):
    def cell(value):
        return (
            '<table:table-cell office:value-type="string">'
            f'<text:p>{escape(str(value))}</text:p></table:table-cell>'
        )

    rows = "".join(
        "<table:table-row>" + "".join(cell(v) for v in row) + "</table:table-row>" for row in ROWS
    )
    content = (
        '<?xml version="1.0" encoding="UTF-8"?>'
        '<office:document-content '
        'xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" '
        'xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" '
        'xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">'
        '<office:body><office:spreadsheet>'
        '<table:table table:name="UStats">' + rows + "</table:table>"
        "</office:spreadsheet></office:body></office:document-content>"
    )
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("mimetype", "application/vnd.oasis.opendocument.spreadsheet")
        z.writestr("content.xml", content)


def make_csv(path):
    def q(value):
        return '"' + str(value).replace('"', '""') + '"'

    lines = [",".join(q(v) for v in row) for row in ROWS]
    with open(path, "w", encoding="utf-8") as handle:
        handle.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    make_xlsx(f"{out}/UStats.xlsx")
    make_ods(f"{out}/UStats.ods")
    make_csv(f"{out}/UStats.csv")
    print("wrote UStats.xlsx, UStats.ods, UStats.csv to", out)
