#!/usr/bin/env python3
"""文档自检：设计稿索引是否漏项、Markdown 内链是否失效。

用法：python3 scripts/check_docs.py
退出码非 0 表示有问题，CI 与 check.sh 会拦住。
"""
import io
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DESIGN = os.path.join(ROOT, 'docs', 'design')
LINK_RE = re.compile(r'\[[^\]]*\]\(([^)]+)\)')
errors = []
warns = []


def read(path):
    return io.open(path, encoding='utf-8').read()


def local_links(text):
    out = []
    for m in LINK_RE.finditer(text):
        url = m.group(1).strip()
        if url.startswith(('http://', 'https://', '#', 'mailto:')):
            continue
        out.append(url.split('#')[0])
    return out


# 1. 索引覆盖与死链
index_path = os.path.join(DESIGN, 'README.md')
if not os.path.exists(index_path):
    errors.append('缺少设计稿索引 docs/design/README.md')
    index_text = ''
else:
    index_text = read(index_path)
    designs = sorted(
        f for f in os.listdir(DESIGN) if f.endswith('.md') and f != 'README.md'
    )
    for f in designs:
        if f not in index_text:
            errors.append(f'设计稿未进索引：docs/design/{f}')
    for link in local_links(index_text):
        if link and not os.path.exists(os.path.join(DESIGN, link)):
            errors.append(f'索引里的链接失效：docs/design/{link}')
    # 反向：索引提到了不存在的文件
    for name in re.findall(r'\]\((P\d[\w\-]*\.md|B-[\w\-]*\.md)\)', index_text):
        if not os.path.exists(os.path.join(DESIGN, name)):
            errors.append(f'索引指向不存在的设计稿：{name}')

# 2. 顶层文档内链
for name in ('README.md', 'CHANGELOG.md', 'TESTING.md'):
    path = os.path.join(ROOT, name)
    if not os.path.exists(path):
        continue
    for link in local_links(read(path)):
        if link and not os.path.exists(os.path.join(ROOT, link)):
            errors.append(f'{name} 的链接失效：{link}')

# 3. 结构底线：至少两个二级小节（早期稿结构与现行六节不同，不强求一致）
for f in sorted(os.listdir(DESIGN)):
    if not f.endswith('.md') or f == 'README.md':
        continue
    text = read(os.path.join(DESIGN, f))
    if len(re.findall(r'^## ', text, flags=re.M)) < 2:
        warns.append(f'{f} 二级小节少于 2 个，可能是空稿')

# 4. 状态行口径
for f in sorted(os.listdir(DESIGN)):
    if not f.endswith('.md') or f == 'README.md':
        continue
    m = re.search(r'^- 状态：(.*)$', read(os.path.join(DESIGN, f)), flags=re.M)
    if not m:
        warns.append(f'{f} 缺「- 状态：」行')
    elif '已完成' not in m.group(1):
        warns.append(f'{f} 状态未标已完成：{m.group(1).strip()}')

for w in warns:
    print(f'警告：{w}')
if errors:
    for e in errors:
        print(f'错误：{e}')
    sys.exit(1)
print(f'文档检查通过：设计稿 {len(os.listdir(DESIGN)) - 1} 份，索引完整，内链有效'
      + (f'，{len(warns)} 条警告' if warns else ''))