#!/usr/bin/env python3
"""Builds the clinician review packet for the first-aid guides.

    python3 tools/review-packet/build.py ~/Desktop/pocket-nomad-clinician-review

Writes, into the output folder:
  1-first-aid-guides.pdf   every first-aid guide as the app shows it, one per page, each
                           step labelled (e.g. 22.5 = guide 22, item 5) so feedback can
                           point at it, with an "OK / changes needed" box per guide
  2-evidence-check.pdf     docs/MEDICAL-REVIEW.md (sources, what changed, open questions)
  3-sign-off-form.pdf      one-page sign-off form
Re-run it whenever the guides change; the cover states the commit it was built from.
Needs Google Chrome (headless print to PDF). Nothing is sent anywhere.
"""
import html, json, pathlib, re, subprocess, sys, datetime, shutil

ROOT = pathlib.Path(__file__).resolve().parents[2]
GUIDES = ROOT / "App" / "Resources" / "Guides"
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

CSS = """
@page { size: Letter; margin: 0.7in 0.7in 0.75in 0.9in; }
body { font: 11pt/1.45 -apple-system, "Helvetica Neue", Arial, sans-serif; color: #1b1b1b; }
h1 { font-size: 22pt; margin: 0 0 6pt; } h2 { font-size: 14pt; margin: 14pt 0 4pt; }
h3 { font-size: 11.5pt; margin: 10pt 0 2pt; }
.guide { page-break-before: always; }
.packet { padding-left: 0.5in; }
.gtitle { font-size: 17pt; font-weight: 700; margin: 0; } .gnum { color: #c25b00; margin-right: 6pt; }
.gsum { color: #555; margin: 2pt 0 8pt; }
li, p, .callout { position: relative; }
.ref { position: absolute; top: 1pt; width: 0.42in; text-align: right; font: 8.5pt ui-monospace, Menlo, monospace; color: #c25b00; }
.callout { border-left: 3pt solid #999; background: #f4f4f4; padding: 5pt 9pt; margin: 8pt 0; }
.callout.warn { border-color: #d98c00; background: #fff6e5; } .callout.danger { border-color: #c62828; background: #fdecec; }
.callout.tip { border-color: #2e7d32; background: #edf7ee; }
.verdict { margin-top: 14pt; border: 1pt solid #999; padding: 6pt 9pt; font-size: 10pt; }
.box { display: inline-block; width: 10pt; height: 10pt; border: 1pt solid #333; vertical-align: -1pt; margin: 0 4pt 0 12pt; }
.lines { border-bottom: 1pt solid #bbb; height: 18pt; }
table { border-collapse: collapse; width: 100%; font-size: 9pt; margin: 6pt 0; } td, th { border: 1pt solid #ccc; padding: 3pt 5pt; vertical-align: top; text-align: left; }
th { background: #f0f0f0; } .muted { color: #666; font-size: 9.5pt; } code { font-size: 9pt; }
.toc { columns: 2; font-size: 10pt; } .toc div { break-inside: avoid; }
.field { margin: 9pt 0; } table.form { font-size: 11pt; margin-top: 10pt; } table.form td { border: 0; padding: 7pt 4pt; }
table.form td:first-child { width: 1.55in; font-weight: 700; }
.box { margin-left: 0; } .opt { display: inline-block; margin-right: 12pt; white-space: nowrap; }
.line { border-bottom: 1pt solid #333; height: 16pt; } .inl { display: inline-block; border-bottom: 1pt solid #333; width: 2.4in; height: 13pt; vertical-align: bottom; }
.fill { display: inline-block; border-bottom: 1pt solid #333; width: 4.6in; height: 14pt; vertical-align: bottom; }
"""

def git(*args):
    return subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True).stdout.strip()

def stamp():
    return f"Built {datetime.date.today().isoformat()} from commit {git('rev-parse', '--short', 'HEAD')}"

def first_aid():
    index = json.loads((GUIDES / "index.json").read_text())
    return next(c for c in index["categories"] if c["id"] == "first-aid")["guides"]

def label(body, n):
    """Puts a reference label (n.k) on every list item, paragraph and callout box."""
    k = 0
    def tag(m):
        nonlocal k
        k += 1
        return f'{m.group(0)}<span class="ref">{n}.{k}</span>'
    return re.sub(r'<li>|<p>|<div class="callout[^"]*">', tag, body)

# Lines every reference up in the left gutter, however deeply its item is indented.
ALIGN_REFS = """<script>
const x0 = document.body.getBoundingClientRect().left;
for (const r of document.querySelectorAll('.ref')) {
  r.style.left = (x0 - r.parentElement.getBoundingClientRect().left) + 'px';
}
</script>"""

def page(title, body):
    return f'<!doctype html><html><head><meta charset="utf-8"><title>{html.escape(title)}</title><style>{CSS}</style></head><body><div class="packet">{body}</div>{ALIGN_REFS}</body></html>'

def guides_html():
    guides = first_aid()
    toc = "".join(f'<div>{i}. {html.escape(g["title"])}</div>' for i, g in enumerate(guides, 1))
    parts = [f"""<h1>Pocket Nomad: first-aid guides for clinical review</h1>
<p class="muted">{stamp()}. {len(guides)} guides, shown exactly as the app shows them.</p>
<p>Every step, paragraph and box has a reference in the left margin (for example <b>22.5</b> = guide 22, item 5).
Please use these when you note a change. Mark each guide OK or Changes needed in the box at its end, and add
comments in this PDF or in a separate note, whichever is easier.</p>
<p>The evidence check behind these guides (sources, earlier changes, open questions) is in <b>2-evidence-check.pdf</b>.
The main open questions are on snakebite (guide {next(i for i, g in enumerate(guides, 1) if g["id"] == "snakebite")}).</p>
<h2>Guides</h2><div class="toc">{toc}</div>"""]
    for i, g in enumerate(guides, 1):
        body = (GUIDES / g["file"]).read_text()
        parts.append(f"""<section class="guide"><p class="gtitle"><span class="gnum">{i}</span>{html.escape(g["title"])}</p>
<div class="gsum">{html.escape(g.get("summary", ""))}</div>{label(body, i)}
<div class="verdict"><b>Guide {i}:</b><span class="box"></span>OK as written<span class="box"></span>Changes needed (refs: ____________________)
<div class="lines"></div><div class="lines"></div></div></section>""")
    return page("Pocket Nomad first-aid guides", "".join(parts))

def md_to_html(md):
    """Enough Markdown for MEDICAL-REVIEW.md: headings, tables, lists, bold, italics, code, links."""
    def inline(t):
        t = html.escape(t, quote=False)
        t = re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", t)
        t = re.sub(r"(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])", r"<i>\1</i>", t)
        t = re.sub(r"`(.+?)`", r"<code>\1</code>", t)
        t = re.sub(r"\[(.+?)\]\((https?://[^)]+)\)", r'<a href="\2">\1</a>', t)
        return t
    out, lines, i = [], md.splitlines(), 0
    while i < len(lines):
        line = lines[i]
        if line.startswith("|"):
            rows = []
            while i < len(lines) and lines[i].startswith("|"):
                cells = [c.strip() for c in lines[i].strip().strip("|").split("|")]
                if not all(re.fullmatch(r":?-{3,}:?", c) for c in cells):
                    rows.append(cells)
                i += 1
            out.append("<table>" + "".join(
                "<tr>" + "".join(f"<{'th' if r == 0 else 'td'}>{inline(c)}</{'th' if r == 0 else 'td'}>" for c in row) + "</tr>"
                for r, row in enumerate(rows)) + "</table>")
            continue
        m = re.match(r"(#{1,3}) (.*)", line)
        if m:
            out.append(f"<h{len(m.group(1))}>{inline(m.group(2))}</h{len(m.group(1))}>")
        elif re.match(r"\s*[-*] ", line):
            items = []
            while i < len(lines) and re.match(r"\s*[-*] ", lines[i]):
                items.append(f"<li>{inline(re.sub(r'^\s*[-*] ', '', lines[i]))}</li>"); i += 1
            out.append("<ul>" + "".join(items) + "</ul>"); continue
        elif re.match(r"\d+\. ", line):
            items = []
            while i < len(lines) and re.match(r"\d+\. ", lines[i]):
                items.append(f"<li>{inline(re.sub(r'^\d+\. ', '', lines[i]))}</li>"); i += 1
            out.append("<ol>" + "".join(items) + "</ol>"); continue
        elif line.strip():
            para = [line]
            while i + 1 < len(lines) and lines[i + 1].strip() and not re.match(r"(#|\||\s*[-*] |\d+\. )", lines[i + 1]):
                i += 1; para.append(lines[i])
            out.append(f"<p>{inline(' '.join(para))}</p>")
        i += 1
    return "".join(out)

def evidence_html():
    md = (ROOT / "docs" / "MEDICAL-REVIEW.md").read_text()
    return page("Evidence check", f'<p class="muted">{stamp()}.</p>' + md_to_html(md))

def form_html():
    n = len(first_aid())
    return page("Sign-off form", f"""<h1>Clinical review sign-off</h1>
<p class="muted">Pocket Nomad first-aid guides. {stamp()}.</p>
<p>I have reviewed the first-aid guides in Pocket Nomad listed below for consistency with current published
first-aid guidance (for example the 2024 AHA/American Red Cross Guidelines for First Aid and the 2025 AHA
Guidelines for CPR and ECC) as of the date below. Any changes I requested are listed on this form or in my
attached notes, and I sign off on the guides on the condition that those changes are made.</p>
<p>This is a review of written educational content. It is not medical advice, not an endorsement of the app
or its developer, and does not create a clinician-patient relationship with anyone who uses the app.</p>
<table class="form"><tr><td>Guides reviewed</td><td><span class="opt"><span class="box"></span>All {n}</span><span class="opt"><span class="box"></span>Only: <span class="inl"></span></span></td></tr><tr><td>Changes requested</td><td><span class="opt"><span class="box"></span>None</span><span class="opt"><span class="box"></span>Yes, refs: <span class="inl"></span></span></td></tr><tr><td>Name</td><td><div class="line"></div></td></tr><tr><td>Credential</td><td><span class="opt"><span class="box"></span>EMT</span><span class="opt"><span class="box"></span>Paramedic</span><span class="opt"><span class="box"></span>RN</span><span class="opt"><span class="box"></span>NP / PA</span><span class="opt"><span class="box"></span>MD / DO</span><span class="opt"><span class="box"></span>Other: ______</span></td></tr><tr><td>Specialty / experience</td><td><div class="line"></div></td></tr><tr><td>License state and number</td><td><div class="line"></div><span class="muted">Kept private by the developer to confirm the license. Never published or shared.</span></td></tr><tr><td>How to credit you</td><td><span class="opt"><span class="box"></span>Name and credential</span><br><span class="opt"><span class="box"></span>Credential and state only, e.g. "a Texas-licensed paramedic"</span><br><span class="opt"><span class="box"></span>Not at all</span></td></tr><tr><td>Date of review</td><td><div class="line" style="width:2in"></div></td></tr><tr><td>Signature</td><td><div class="line" style="height:26pt"></div></td></tr></table>
<p class="muted" style="margin-top:12pt">The developer will show the credit you choose on the app's About screen and in its public source
repository, with the review date, and will ask you again before adding any guide you have not reviewed.</p>""")

def to_pdf(html_text, out_pdf, tmp):
    src = tmp / (out_pdf.stem + ".html")
    src.write_text(html_text)
    out_pdf.unlink(missing_ok=True)
    # Its own throwaway profile, so a running Chrome can't lock it out.
    r = subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--mute-audio", "--no-pdf-header-footer",
                        f"--user-data-dir={tmp / 'chrome-profile'}", "--no-first-run",
                        f"--print-to-pdf={out_pdf}", src.as_uri()], capture_output=True, text=True)
    # Chrome sometimes exits non-zero while shutting down (e.g. display asleep) after writing the
    # PDF, so success is judged by the fresh file, not the exit code.
    if not out_pdf.exists() or out_pdf.stat().st_size == 0:
        sys.exit(f"Chrome could not print {out_pdf.name}:\n{r.stderr[-800:]}")

def main():
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "review-packet").expanduser()
    out.mkdir(parents=True, exist_ok=True)
    tmp = out / ".html"
    tmp.mkdir(exist_ok=True)
    to_pdf(guides_html(), out / "1-first-aid-guides.pdf", tmp)
    to_pdf(evidence_html(), out / "2-evidence-check.pdf", tmp)
    to_pdf(form_html(), out / "3-sign-off-form.pdf", tmp)
    shutil.rmtree(tmp)
    print("wrote", out)

if __name__ == "__main__":
    main()
