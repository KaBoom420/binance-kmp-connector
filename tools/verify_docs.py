#!/usr/bin/env python3
"""Check repository links, route tables and the generated Dokka reference without network access."""
from collections import Counter
from html.parser import HTMLParser
from pathlib import Path
import re
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
HTML = ROOT / "build" / "dokka" / "html"
REPOSITORY = "https://github.com/KaBoom420/binance-kmp-connector/"
VERSION = re.search(r'^version = "([^"]+)"', (ROOT / "build.gradle.kts").read_text(), re.M).group(1)


class References(HTMLParser):
    """Collect referenced pages, local assets and possible hyperlink destinations."""

    def __init__(self):
        super().__init__()
        self.links = []
        self.anchors = set()

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        for key in ("href", "src"):
            if values.get(key):
                self.links.append(values[key])
        if values.get("id"):
            self.anchors.add(values["id"])
        if tag == "a" and values.get("name"):
            self.anchors.add(values["name"])


def read_page(path):
    refs = References()
    text = path.read_text(encoding="utf-8")
    if path.suffix == ".md":
        # The guides use inline links and unique, plain-text headings.
        text = re.sub(r"```.*?```", "", text, flags=re.S)
        for heading in re.findall(r"^#+ (.+)$", text, re.M):
            slug = re.sub(r"[^\w -]", "", heading.lower()).replace(" ", "-")
            refs.anchors.add(slug)
        refs.links.extend(re.findall(r"\[[^]\n]*]\(([^)]+)\)", text))
    refs.feed(text)
    return refs


def check_target(page, link, all_pages):
    """Resolve the same relative URLs that a browser or GitHub would use."""
    url = urlsplit(link)
    if link.startswith(REPOSITORY + "blob/"):
        prefix = REPOSITORY + f"blob/v{VERSION}/"
        if not link.startswith(prefix):
            return False
        target = ROOT / unquote(link[len(prefix):].split("#")[0])
    elif url.scheme in {"https", "http", "mailto", "data"}:
        return True
    else:
        target = (page.parent / unquote(url.path)).resolve() if url.path else page
    if not target.is_relative_to(ROOT) or not target.exists():
        return False
    if not url.fragment:
        return True
    if target.suffix == ".kt" and re.fullmatch(r"L\d+", url.fragment):
        return 1 <= int(url.fragment[1:]) <= len(target.read_text().splitlines())
    return target in all_pages and unquote(url.fragment) in all_pages[target].anchors


def check_routes():
    """Compare every rendered product, method and path to the independent test catalogue."""
    fixture = ROOT / "src/commonTest/kotlin/io/github/kaboom420/binance/Contracts.kt"
    contracts = Counter()
    for line in fixture.read_text().splitlines():
        if line.strip().startswith(("USD_M ", "COIN_M ")):
            product, operation, method, path, _ = line.split()
            contracts[product, operation, method, path] += 1
    rendered = Counter()
    for line in (ROOT / "docs/coverage.md").read_text().splitlines():
        if line.startswith("| `") and "<br>" in line:
            name, method, usd, coin = (s.strip() for s in line.strip("|").split("|"))
            for product, path in (("USD_M", usd), ("COIN_M", coin)):
                if path != "—":
                    rendered[product, name.split("`")[1], method, path.strip("`")] += 1
    if not contracts or contracts != rendered:
        raise ValueError(f"Missing routes {contracts - rendered}. Extra routes {rendered - contracts}.")
    return len(contracts)


def main():
    if not (HTML / "index.html").is_file():
        raise FileNotFoundError("Run ./gradlew dokkaGenerate first")
    files = [*ROOT.glob("*.md"), *(ROOT / "docs").rglob("*.md"), *HTML.rglob("*.html")]
    pages = {file: read_page(file) for file in files}
    invalid = []
    for page, data in pages.items():
        for link in data.links:
            if not check_target(page, link, pages):
                invalid.append((page.relative_to(ROOT).as_posix(), link))
    if invalid:
        raise ValueError(f"Broken references ({len(invalid)}), first ten: {invalid[:10]}")
    links = sum(len(refs.links) for refs in pages.values())
    print(f"Checked {len(files)} pages, {links} references and {check_routes()} product routes.")


if __name__ == "__main__":
    main()
