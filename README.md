# 法典检索 LawBox

离线优先的中国法律法规全文检索工具：**安卓 App + 桌面版**。安装包里就带着法条，飞行模式也能搜。

- **内置库**：2,657 部法规 / 122,622 条法条（宪法、法律、行政法规、司法解释）
- **扩展包**：3,106 部 / 123,717 条（部门规章），可在应用内一键下载（12 MB）
- **在线模式**：安卓端内嵌 WebView 直接打开[国家法律法规数据库](https://flk.npc.gov.cn/)，桌面端调用系统浏览器，核对官方最新文本
- **自动更新**：每次启动查一次 GitHub Release，有新版本才弹窗，没有就静默
- **桌面版**：Windows / macOS / Linux 通用，一个 jar + 一份语料，解压双击即用（只要求 Java 8+）
- **零第三方依赖、不用 Gradle**：JDK 17 + Android SDK 命令行直接出包；桌面版纯 Swing，一个源文件

## 它解决什么

法学生和实务人搜法条时的真实痛点：网页版要联网、APP 版要么要登录要么跳广告、离线包要么得自己下载 PDF。这里把 20 多万条法条装进两个 8.5 MB 的包（安卓 APK / 桌面 zip）：输入关键词，全库流式扫描，回车就有结果。

## 怎么用

### 安卓

1. 输入关键词，多个词用空格分隔，**全部命中才显示**（AND）。例：`善意取得 动产`、`故意杀人 自首`
2. 结果按「法规名 + 条号」排列，点开看全文，可一键复制
3. 「下载扩展包」拉入部门规章，再搜一次就能同时命中也部门规章
4. 「导出离线包」把内置条文库写成 `lawbox-core.tsv.gz`，路径会弹窗告知，可拷走备份或发给同学

### 桌面版

发布页下载 `lawbox-desktop-1.2.0.zip`，解压后 Windows 双击 `启动.bat`；macOS / Linux 执行 `java -jar lawbox-desktop.jar`。功能与安卓端一致，另外支持「导入扩展包」直接选本地 zip。

## 自动更新怎么做的（不需要服务器）

1. 启动时 `GET https://github.com/OWNER/lawbox-app/releases/latest`，这个地址会 302 到 `/releases/tag/vX.Y.Z`，从跳转地址里读出版本号——不消耗 API 配额，也不怕匿名限流
2. 版本号比当前新，才去 HEAD 一次安装包地址确认真的存在，然后弹窗询问
3. 安卓交给系统 DownloadManager 下载并调起安装器；桌面下载 zip 后写一个「等待—解压—覆盖—重启」的批处理，自动回到新版本
4. 没网、被墙、接口异常：一律静默跳过，离线功能完全不受影响

## 安装

- 安卓：到 [Releases](https://github.com/np7205750-web/lawbox-app/releases) 下载 `lawbox-x.y.z.apk`，允许安装未知来源即可
- 桌面：同一个 Release 里下 `lawbox-desktop-x.y.z.zip`

## 技术要点

- **存储格式**：`assets/clauses.tsv.gz`，每行 `法规id \t 章节 \t 条号 \t 正文`；`assets/laws.tsv` 首行为 `# 法规数 条文数` 元信息，后每行 `id \t 名称 \t 法域 \t 条数`
- **检索**：GZIP 流式解码 + 逐行子串匹配，不把 50 MB 文本读进内存，也不依赖 SQLite/分词库；命中上限 500 条，每 20,000 行上报一次进度
- **扩展包**：一个 zip（`clauses.tsv.gz` + `laws.tsv`），下载到私有目录后直接参与检索，可删除还原
- **两端共用语料**：安卓读 `assets/`，桌面读 `data/`，同一份构建脚本产出
- **签名**：`scripts/debug.jks`（仓库里以 base64 存放）固定不变，保证升级可覆盖安装；这是自签名调试级证书，不做安全承诺，只保证版本连续性
- **兼容性**：安卓 minSdk 21，单 dex，只申请 `INTERNET` 与 `REQUEST_INSTALL_PACKAGES`；桌面 Java 8+，Windows 7/10/11 均可

## 自己构建

```bash
# 1. 准备语料（只拉需要的法域，不用全部 847 MB）
git clone --depth 1 --filter=blob:none --sparse https://github.com/LawRefBook/Laws.git /tmp/Laws
cd /tmp/Laws && git sparse-checkout set 宪法 宪法相关法 民法典 民法商法 刑法 经济法 社会法 行政法 司法解释 行政法规 其他

# 2. 生成离线库（约 30 秒）
python3 tools/build_corpus.py assets

# 3. 安卓出包（需要 JDK 17 + Android SDK platform 34 / build-tools 34）
bash scripts/build.sh

# 4. 桌面版出包（只要 JDK）
javac -encoding UTF-8 --release 8 -d desktop/build desktop/src/LawBoxDesktop.java
jar cfe desktop/lawbox-desktop.jar LawBoxDesktop -C desktop/build .
```

也可以在 Actions 页面手动跑「发布」，它会把语料拉下来、输出 APK + 扩展包 + 桌面版 zip，并建 tag 与 Release。

## 数据与声明

- 法条文本来自国家法律法规数据库公开数据（[LawRefBook/Laws](https://github.com/LawRefBook/Laws) 整理）；法律法规不受著作权保护，可自由使用
- 本应用是检索工具，**不提供法律意见**；引用以官方发布的正式文本为准
- 已知不足：条文切分依赖「第 X 条」行首格式，个别格式异常的文件可能漏条；检索是子串匹配，不做分词与同义词

## 许可

代码 MIT。语料按上述声明使用。
