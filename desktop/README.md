# 桌面版（Windows / macOS / Linux）

与安卓端共用同一套离线语料（`assets/clauses.tsv.gz` + `assets/laws.tsv`），纯 Java Swing，零第三方依赖，只要求本机有 Java 8+。

- `src/LawBoxDesktop.java` — 全部代码，一个文件：语料解析、GZIP 流式检索、扩展包下载/导入、导出离线包、在线数据库
- `dist/启动.bat` — Windows 双击启动的入口
- `dist/使用说明.txt` — 终端用户看的说明

## 构建

```bash
javac -encoding UTF-8 --release 8 -d build src/LawBoxDesktop.java
jar cfe lawbox-desktop.jar LawBoxDesktop -C build .
```

产物是同目录带 `data/` 的 `lawbox-desktop.jar`。命令行自检（不启界面）：

```bash
java -jar lawbox-desktop.jar --selftest 善意取得
# 库：2657 122622　扩展包：未安装
# 查询「善意取得」命中 28 条，耗时 498 ms
# 首条：中华人民共和国民法典 · 第九章 所有权取得的特别规定 · 第三百一十一条
```

## 设计取舍

- **不用 Electron / JCEF**：那会把 8.5 MB 的包变成 80 MB 以上，而这里只需要一个搜索框和一段文本。
- **不做分词、不上 SQLite**：20 万条条文线性扫描 0.5 秒左右就够快，省掉索引文件与构建时间。
- **数据与程序分离**：`data/` 可以是只读目录，扩展包落在可写位置；找不到语料时给明确提示而不是白屏。
- **在线库只调系统浏览器**：不在桌面端内嵌浏览器内核，避免又一台“内存黑洞”。
