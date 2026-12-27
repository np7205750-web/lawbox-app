# -*- coding: utf-8 -*-
"""把 LawRefBook 的 Markdown 语料压成离线库：clauses.tsv.gz + laws.tsv

用法：
    git clone --depth 1 --filter=blob:none --sparse https://github.com/LawRefBook/Laws.git /tmp/Laws
    cd /tmp/Laws && git sparse-checkout set 宪法 宪法相关法 民法典 民法商法 刑法 经济法 社会法 行政法 司法解释 行政法规 其他
    python3 tools/build_corpus.py assets
    python3 tools/build_corpus.py pack "部门规章"   # 扩展包，不入库
"""
import os, re, sys, gzip

SRC = "/tmp/Laws"
DIRS = ["宪法", "宪法相关法", "民法典", "民法商法", "刑法", "经济法",
        "社会法", "行政法", "司法解释", "行政法规", "其他"]
OUT = sys.argv[1]
if len(sys.argv) > 2:
    DIRS = sys.argv[2].split(",")

# 输出目录可能被 .gitignore 排空（CI 里就是这种情况），必须自己建
os.makedirs(OUT, exist_ok=True)

RE_ARTICLE = re.compile(r"^第[一二三四五六七八九十百千零〇0-9]+条(之[一二三四五六七八九十]+)?[ 　]?")
RE_CHAPTER = re.compile(r"^#{2,4}\s*(.+)$")

def clean(s):
    return s.replace("\t", " ").replace("\r", "").strip()

laws, clauses = [], []
for d in DIRS:
    base = os.path.join(SRC, d)
    if not os.path.isdir(base):
        print("跳过不存在的法域：" + d)
        continue
    for root, _, files in os.walk(base):
        for fn in sorted(files):
            if not fn.endswith(".md"):
                continue
            path = os.path.join(root, fn)
            try:
                text = open(path, encoding="utf-8").read()
            except Exception:
                continue
            lines = text.split("\n")
            title = ""
            for ln in lines[:6]:
                if ln.startswith("# "):
                    title = clean(ln[2:])
                    break
            if not title:
                title = clean(fn[:-3])
            law_id = len(laws)
            chapter = "正文"
            cur_no, cur_buf = None, []
            rows = []

            for ln in lines:
                s = ln.strip()
                m = RE_CHAPTER.match(s)
                if m and not RE_ARTICLE.match(s):
                    if cur_no is not None:
                        body = clean(" ".join(cur_buf))
                        if body:
                            rows.append((chapter, cur_no, body))
                    cur_no, cur_buf = None, []
                    chapter = clean(m.group(1))
                    continue
                if s.startswith("<!--") or s.startswith("# "):
                    continue
                if RE_ARTICLE.match(s):
                    if cur_no is not None:
                        body = clean(" ".join(cur_buf))
                        if body:
                            rows.append((chapter, cur_no, body))
                    head = s.split(" ", 1)[0]
                    cur_no = head.replace("　", "")
                    rest = s[len(head):].strip()
                    cur_buf = [rest] if rest else []
                elif cur_no is not None and s:
                    cur_buf.append(s)
            if cur_no is not None:
                body = clean(" ".join(cur_buf))
                if body:
                    rows.append((chapter, cur_no, body))

            for ch, no, body in rows:
                clauses.append((law_id, ch, no, body))
            count = len(rows)
            if count:
                laws.append((title, d, count, os.path.relpath(path, SRC)))

if not clauses:
    print("没解析到任何条文，检查语料目录 " + SRC)
    sys.exit(1)

with gzip.open(os.path.join(OUT, "clauses.tsv.gz"), "wt", encoding="utf-8", compresslevel=9) as f:
    for c in clauses:
        f.write("%d\t%s\t%s\t%s\n" % c)

with open(os.path.join(OUT, "laws.tsv"), "w", encoding="utf-8") as f:
    f.write("# %d %d\n" % (len(laws), len(clauses)))
    for i, (t, d, n, p) in enumerate(laws):
        f.write("%d\t%s\t%s\t%d\n" % (i, t, d, n))

print("法规 %d 部，条文 %d 条" % (len(laws), len(clauses)))
