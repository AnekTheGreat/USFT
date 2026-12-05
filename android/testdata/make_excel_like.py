"""Builds an .xlsx shaped the way Excel really writes one, for testing the viewer's reading.

The plain sample in make_sample.py writes inline strings only. Real Excel instead writes shared
strings, a styles part that every cell points into, and it leaves empty rows out of the sheet.

Run: python3 android/testdata/make_excel_like.py <outdir>
Expected values are printed so the screen can be checked against them.
"""
import sys
import zipfile
from xml.sax.saxutils import escape

XLSX_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"

# cellXfs: index -> numFmtId
#   0 General, 1 #,##0, 2 0.00%, 3 "$"#,##0.00, 4 mmmm d, yyyy,
#   5 m/d/yy h:mm, 6 0.0, 7 @, 8 h:mm AM/PM, 9 #,##0.00
CELL_XFS = [0, 3, 164, 165, 166, 14, 167, 49, 21, 4]


def col_letter(index):
    name = ""
    while True:
        name = chr(ord("A") + index % 26) + name
        index = index // 26 - 1
        if index < 0:
            return name


def cell(ref, value=None, shared_index=None, style=0, kind=None, formula=None):
    attrs = f' r="{ref}"'
    if style:
        attrs += f' s="{style}"'
    if kind:
        attrs += f' t="{kind}"'
    body = ""
    if formula:
        body += f"<f>{escape(formula)}</f>"
    if shared_index is not None:
        body += f"<v>{shared_index}</v>"
    elif value is not None:
        body += f"<v>{value}</v>"
    if not body:
        return f"<c{attrs}/>"
    return f"<c{attrs}>{body}</c>"


def row(number, cells):
    spans = f' spans="1:{len(cells)}"'
    return f'<row r="{number}"{spans}>{"".join(cells)}</row>'


def build_sheet(rows, merges=None):
    body = "".join(rows)
    merge_xml = ""
    if merges:
        merge_xml = (
            f'<mergeCells count="{len(merges)}">'
            + "".join(f'<mergeCell ref="{ref}"/>' for ref in merges)
            + "</mergeCells>"
        )
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        f'<worksheet xmlns="{XLSX_MAIN}" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        '<dimension ref="A1:F12"/>'
        f"<sheetViews><sheetView workbookViewId=\"0\"/></sheetViews>"
        f"<sheetData>{body}</sheetData>{merge_xml}"
        '<pageMargins left="0.7" right="0.7" top="0.75" bottom="0.75" header="0.3" footer="0.3"/>'
        "</worksheet>"
    )


# Shared strings: 0 plain, 1 rich text (two runs), 2 with a phonetic guide, 3 ampersands/quotes
SHARED_STRINGS = [
    ("UStats", None),
    ("Clicks &amp; opens", None),
    ("Section", "セクション"),
    ('"Live" entries', None),
    ("Phones", None),
    ("Consoles", None),
    ("GTA VI tracker", None),
]


def shared_strings_xml():
    items = []
    for text, phonetic in SHARED_STRINGS:
        if text == "Clicks &amp; opens":
            # Excel splits styled runs into <r> elements.
            items.append(
                "<si><r><rPr><b/></rPr><t>Clicks</t></r><r><t xml:space=\"preserve\"> &amp; opens</t></r></si>"
            )
        elif phonetic:
            items.append(
                f"<si><t>{text}</t><rPh sb=\"0\" eb=\"3\"><t>{phonetic}</t></rPh>"
                "<phoneticPr fontId=\"1\"/></si>"
            )
        else:
            items.append(f'<si><t xml:space="preserve">{text}</t></si>')
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        f'<sst xmlns="{XLSX_MAIN}" count="{len(items)}" uniqueCount="{len(items)}">'
        + "".join(items)
        + "</sst>"
    )


def styles_xml():
    num_fmts = (
        '<numFmts count="3">'
        '<numFmt numFmtId="164" formatCode="0.00%"/>'
        '<numFmt numFmtId="165" formatCode="&quot;$&quot;#,##0.00"/>'
        '<numFmt numFmtId="166" formatCode="mmmm d, yyyy"/>'
        "</numFmts>"
    )
    xf = "".join(
        f'<xf numFmtId="{fmt}" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>'
        for fmt in CELL_XFS
    )
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        f'<styleSheet xmlns="{XLSX_MAIN}">'
        + num_fmts
        + '<fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>'
        + '<fills count="1"><fill><patternFill patternType="none"/></fill></fills>'
        + '<borders count="1"><border/></borders>'
        + '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>'
        + f'<cellXfs count="{len(CELL_XFS)}">{xf}</cellXfs>'
        + "</styleSheet>"
    )


def stats_sheet():
    """Rows 3 and 6 are missing on purpose: Excel does not write empty rows."""
    rows = [
        # header row, all shared strings
        row(1, [
            cell("A1", shared_index=0, kind="s"),
            cell("B1", shared_index=2, kind="s"),
            cell("C1", shared_index=1, kind="s"),
            cell("D1", shared_index=3, kind="s"),
        ]),
        # data
        row(2, [
            cell("A2", shared_index=4, kind="s"),
            cell("B2", 483),
            cell("C2", 0.153846153846154, style=2),          # 15.38%
            cell("D2", 1299.5, style=3),                     # $1,299.50
        ]),
        # row 3 is empty in Excel
        row(4, [
            cell("A4", shared_index=5, kind="s"),
            cell("B4", 41),
            cell("C4", 0.075, style=2),                      # 7.50%
            cell("D4", 499, style=3),                        # $499.00
        ]),
        row(5, [
            cell("A5", shared_index=6, kind="s"),
            cell("B5", 12),
            cell("C5", 44895, style=4),                      # a date
            cell("D5", 44895.520833333336, style=5),         # date + time
        ]),
        # rows 6 and 7 are empty in Excel
        row(8, [
            cell("A8", shared_index=4, kind="s"),
            cell("B8", 1234567, style=1),                    # 1,234,567
            cell("C8", 0.5, style=6),                        # 0.5
            cell("D8", 0.625, style=9),                      # 0.63
        ]),
        row(9, [cell("A9", "total", kind="str"), cell("B9", 1834, formula="SUM(B2:B8)")]),
        row(10, [cell("A10", value=1, kind="b"), cell("B10", "#DIV/0!", kind="e")]),
    ]
    return build_sheet(rows, merges=["A12:D12"])


def offset_sheet():
    """Data that starts at C3, plus a merged title in row 1."""
    rows = [
        row(1, [cell("C1", shared_index=0, kind="s")]),
        row(3, [cell("C3", "col C", kind="str"), cell("D3", "col D", kind="str")]),
        row(4, [cell("C4", 1), cell("D4", 2)]),
    ]
    return build_sheet(rows, merges=["C1:D1"])


def make_xlsx(path):
    workbook = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        f'<workbook xmlns="{XLSX_MAIN}" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        '<fileVersion appName="xl" lastEdited="7" lowestEdited="7" rupBuild="26026"/>'
        '<workbookPr defaultThemeVersion="166925"/>'
        '<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" '
        'windowHeight="12300"/></bookViews>'
        '<sheets><sheet name="Stats" sheetId="1" r:id="rId1"/>'
        '<sheet name="Offset" sheetId="2" r:id="rId2"/></sheets>'
        '<calcPr calcId="191029"/></workbook>'
    )
    rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
        'relationships/worksheet" Target="worksheets/sheet1.xml"/>'
        '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
        'relationships/worksheet" Target="worksheets/sheet2.xml"/>'
        '<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
        'relationships/styles" Target="styles.xml"/>'
        '<Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
        'relationships/sharedStrings" Target="sharedStrings.xml"/></Relationships>'
    )
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-'
        'officedocument.spreadsheetml.sheet.main+xml"/>'
        '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-'
        'officedocument.spreadsheetml.worksheet+xml"/>'
        '<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-'
        'officedocument.spreadsheetml.worksheet+xml"/>'
        '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-'
        'officedocument.spreadsheetml.styles+xml"/>'
        '<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-'
        'officedocument.spreadsheetml.sharedStrings+xml"/></Types>'
    )
    root_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
        'relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>'
    )
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml", content_types)
        z.writestr("_rels/.rels", root_rels)
        z.writestr("xl/workbook.xml", workbook)
        z.writestr("xl/_rels/workbook.xml.rels", rels)
        z.writestr("xl/styles.xml", styles_xml())
        z.writestr("xl/sharedStrings.xml", shared_strings_xml())
        z.writestr("xl/worksheets/sheet1.xml", stats_sheet())
        z.writestr("xl/worksheets/sheet2.xml", offset_sheet())


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    make_xlsx(f"{out}/ExcelLike.xlsx")
    print("wrote", f"{out}/ExcelLike.xlsx")
    print("Expected on screen — sheet Stats (12 rows, blank rows 3, 6, 7, 11, 12 kept):")
    print("  A1 UStats | B1 Section | C1 Clicks & opens | D1 \"Live\" entries")
    print("  B2 483 | C2 15.38% | D2 $1,299.50")
    print("  B4 41 | C4 7.50% | D4 $499.00")
    print("  C5 2022-11-30 (serial 44895) | D5 2022-11-30 12:30")
    print("  B8 1,234,567 | C8 0.5 | D8 0.63")
    print("  A9 total | B9 1834 | A10 TRUE | B10 #DIV/0!")
    print("  Offset sheet: row 1 has UStats in C, data starts row 3, columns A and B empty")
