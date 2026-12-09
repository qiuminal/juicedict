## 0.1.7（2026-12-09）

### 在线翻译

- 首页侧边栏新增翻译入口，页面沿用 Material 3 风格，接入哔哩哔哩 Index-Translate-35B-A3B 在线接口。
- 支持 31 种目标语言；翻译操作由用户主动发起，支持取消、清空、复制和分享译文；编辑原文或切换语言时取消过期请求。
- 修复 RTL 语言选项被自动右对齐的问题，语言下拉列表统一保持左对齐。
- 输入最长 8192 字符；提供请求超时、服务错误、异常响应和过长译文的页面提示。

### 工程与发布

- versionCode 更新为 10、versionName 更新为 0.1.7；正式包包名保持不变，可覆盖安装 v0.1.6。
- Release 工作流继续使用 GitHub Actions 的正式签名密钥和历史证书指纹检查，附件名为 JuiceDict-v0.1.7-release.apk。
- 对外精简日志见 release-notes/v0.1.7.md，与客户端「关于 → 更新日志」保持一致。

## 0.1.6（2026-10-12）

### 加密 MDict（Encrypted=2）支持

- 现象：部分 `Encrypted="2"` 的 `.mdx` 导入后可显示词条数，但查任何词都无结果；词典名显示为占位符 `Title (No HTML code allowed)`。
- 根因：这些词典头部为 `Encrypted="2"`，即**关键字索引区（key-block-info）经 `_fast_encrypt` 加密**（SWAPNIBBLE + 流式 XOR，密钥由该块自身 Adler-32 经 RIPEMD-128 派生，**不需要用户密码**；正文与各关键字块均为明文）。旧代码 `require(!head.isEncrypted)` 本应拦截，但词条数取自明文 preamble 仍能导入，而关键字索引解出乱码 → 查词零结果。
- 修复：
  - 新增纯 Kotlin `engine/mdict/Ripemd128.kt`（RIPEMD-128 实现，对照官方测试向量校验）与 `engine/mdict/MdxKeyBlockCrypto.kt`（`_mdx_decrypt` / `_fast_decrypt`，`key = ripemd128(block[4:8] + 95 36 00 00)`，保留前 8 字节块头）。无新增依赖。
  - `MdxKeyIndex.parse` 增 `encrypted` 参数，`Encrypted & 2` 时先解密 key-block-info 再解压。
  - 导入门槛由「拒绝一切加密」放宽为「仅拒绝需要用户注册码的位 1（Salsa20/8 关键字区前导加密）」：`require(head.encrypted and 0x01 == 0)`。位 1 仍不支持。
- 标题占位符修复：`MdxHeader.title` 把 MdxBuilder 默认占位符 `Title (No HTML code allowed)` 视为空标题，使 `readMdxInfo` 的 `probe.title.ifBlank { dir.name }` 回退到目录名（即词典文件名）。该标题每次扫描重算、不持久化，升级安装即生效，无需重新导入。

### 验证

- 新增单元测试 `app/src/test/java/com/qiuminal/juicedict/engine/mdict/Ripemd128Test.kt`：RIPEMD-128 官方向量、跨块向量、`fastDecrypt` 往返。
- JVM 端到端（真实加密 `.mdx`，4,317,172B，UTF-16，29 关键字块）：`verifyMdict` 解出 64671 词条、87 条抽样记录全部解析；`smokeMdict` 查词渲染链路通过。
- `testDebugUnitTest` 全部通过，`assembleDebug` 通过。真机（ADB serial `52ce1128`）升级安装 debug 包后由用户确认该词典查询正常。
- 版本号更新为 `versionCode = 9`、`versionName = "0.1.6"`。

## 0.1.5（2026-10-06）

### MDict 支持

- 新增 MDX/MDD 词典格式支持：`MdxDictionary` 实现既有 `DictionaryEngine` 契约，沿用 `(offset, size)` 地址模型，未引入参考文档要求的统一抽象层。主源码 14 个文件、2166 行，全在 `engine/mdict/` 下。
- 二进制解析覆盖 MDX 2.0 的 header（UTF-16LE 属性区）、关键字区前导（adler32 + 块表）、record 区前导（4×u64be）；压缩类型支持 raw 与 zlib；LZO1X 已实现并有 fixture 与差分模糊测试，但语料中 LZO 块数为 0，未经真实词典验证。
- 排序与查找规则由 header 驱动：全部 7 部语料 MDX 声明 `StripKey=Yes`，全部 8 部 MDD 声明 `StripKey=No`，`KeyCaseSensitive=No`；属性名大小写不一致（`StripKey` / `Stripkey`），解析按大小写无关处理。
- 链接处理：`@@@LINK` 重定向与 `entry://` 内部跳转均改写为应用内 `juice://lookup/` 方案，保留 `#frag` 片段。普查样本 718,618 条链接。
- 多卷资源：Wi‑Fi 导入中 `<base>.1.mdd`、`<base>.2.mdd` 与同名 `.mdx` 归为同一词典组。
- 已知限制（发布说明中不体现，仅供维护）：MDD 中的图片/音频尚未渲染到正文 UI；加密词典仅识别并友好报错，未实现解密；MDict 1.2 未实现；GBK/Big5 编码分支未经真实文件验证。

### Wi‑Fi 导入 MDict 修复

- 现象：真机通过 Wi‑Fi 导入 `.mdx` 时提示「格式不支持」，无法导入。
- 根因：手机端上传页面 `app/src/main/assets/wifi/import.html` 的扩展名白名单 `OK_EXT` 只有 `.ifo/.idx/.idx.gz/.dict/.dict.dz/.syn`，在发起上传请求之前就把 `.mdx/.mdd` 判为不支持；后端 `WifiImportEngine` 本身已能接收 MDict。
- 修复一：白名单加入 `.mdx/.mdd`，页面说明同步为「StarDict（.ifo / .idx / .dict）或 MDict（.mdx / .mdd）」。
- 修复二：上传分为两个阶段，`.mdx` 与 `.dict/.dict.dz` 放在最后阶段上传，确保同一词典的 `.mdd` 与元数据先落地；仍保持最多 3 路上传并发。
- 修复三：`WifiImportEngine` 在只有 MDD 暂存时不再误判为缺失元数据的 StarDict，MDX 到达时一次性收集全部 `.mdd` 部件；孤立 MDD 在收尾时报「缺少 .mdx 文件」。
- 新增回归测试：`app/src/test/js/wifi-import.test.js`（无依赖 Node 测试，覆盖 MDX/MDD 接纳、MDD 先于 MDX、StarDict 主体顺序、三路并发与 `/finish` 单次调用，3 项通过）；`WifiImportEngineTest` 补充多部件与孤立 MDD 用例（25 项通过）。

### 词典管理标签

- 导入的词典不再显示「已导入」，改为显示实际格式：主文件为 `.mdx` 显示「MDict」，其余显示「StarDict」；内置词典继续显示「内置」。
- 实现方式：`DictionaryAdapter` 依据 `DictionaryInfo.dictFileName`（由 `readStarDictInfo` / `readMdxInfo` 在扫描时写入）判定，不新增字段、不迁移存储。

### 工程与验证

- 版本号更新为 `versionCode = 8`、`versionName = "0.1.5"`。
- 本地验证：`testDebugUnitTest` 全部通过；`assembleDebug` 通过；Node 回归测试 3/3 通过。
- 真机验证（ADB serial `52ce1128`，`23127PN0CC`）：按 `xinhua.1.mdd → xinhua.mdd → xinhua.mdx` 顺序上传真实《新华字典12》（5,547,152B / 9,954,875B / 963,072B），两个 MDD 返回 `import:null`，MDX 返回 `ok:true`，`/finish` 返回 `imported=[]`、`incomplete=[]`；词典管理页显示 `xinhua` 15776 词条、`上古擬音 (Baxter-Sagart)` 12153 词条，标签均为「MDict」，内置 `CC-CEDICT` 显示「内置」。
- 发布工作流更新为 `release-v0.1.5.yml`（沿用唯一工作流规范，保留 workflow_dispatch、无 schedule、不使用 `android-actions/setup-android`）。
- 对外精简日志见 `release-notes/v0.1.5.md`，与客户端「关于 → 更新日志」保持核心内容一致。



### 词典查询

- 修复部分采用 dictzip 压缩正文（`.dict.dz`）的词典，查询**位于文件末尾数据块内的词条**时会卡住、查不出来的问题。
- 复现案例：朗道汉英词典 `stardict-langdao-ce-gb-2.4.2` 中「鼎」「鼎力」「鼎沸」等词条均可稳定复现查询失败，而同类软件 ColorDict 可正常查出，说明词典数据本身完好。
- 排查结论（索引层无问题）：
  - `.idx` 解析出 405719 条，与 `.ifo` 的 `wordcount=405719` 一致；
  - 「鼎」位于文件序 404338，`offset=13121679`、`size=25`，前后条目偏移连续自洽（`黯然`+73 → `黯然神伤`+29 → `鼎`+25 → `鼎力`+16 → `鼎沸`+18）；
  - 该词典 `.idx` 使用 UTF-8 词条与**大端序** offset/size，引擎解析正确；
  - 复现引擎的排序与二分查找：`lowerBound(鼎)` 命中且比较结果为 0，排序无违规。
- 根因：`DictZipReader.chunk()` 解压 dictzip 块时的循环条件不完整。dictzip 的每个块是独立 raw deflate 片段，**末尾块通常没有正常的 deflate 流结束标记**；当块的实际解压长度不足一个 `chunkLength`（该词典末块为 46876/58315 字节）时，`inflate()` 持续返回 0 而 `finished()` 恒为 false，`while (!finished() && n < buffer.size)` 永远成立，形成死循环。
  - 前序块恰好解压满 `chunkLength`，循环因 `n < buffer.size` 不成立而自然退出，因此该缺陷只在**末尾块**暴露，表现为"只有文件靠后的词条查不出来"。
- 修复：`inflate()` 返回 0 且 `needsInput()` 或 `needsDictionary()` 为真时立即结束循环，不再依赖 `finished()`。
- 修复验证：以真实词典复现，修复前读取末块在 600 秒超时内无法返回；修复后 1 毫秒完成，`鼎 → an ancient cooking vessel`、`鼎力 → your kind effort`、`鼎沸 → noisy and confused`、首条 `一 → a; an; each; ...` 全部正确。
- 新增回归测试 `DictZipLastChunkTest`：构造末块长度不足一个 chunk 的 dictzip，断言读取不挂死且内容正确（含 20 秒超时保护），覆盖"末块不足"与"跨完整块/末尾块连续读取"两种场景。

### 工程与验证

- 版本号更新为 `versionCode = 7`、`versionName = "0.1.4"`。
- 本地验证：`testDebugUnitTest` 79 项全部通过（含新增 2 项 dictzip 末块回归）；`assembleRelease` 通过。
- Release APK 使用历史正式签名证书验证通过。
- 发布工作流改用 runner 预装 Android SDK：`android-actions/setup-android` 会安装已被 Android 官方仓库移除的 `tools` 包，报 `Failed to find package 'tools'` 并以 exit 1 失败。移除该 Action，改为导出 `ANDROID_HOME` 并断言 `build-tools/35.0.0`、`platforms/android-35` 存在。
- 删除已完成使命的旧工作流 `release-v0.1.1.yml`（v0.1.2）与 `release-v0.1.3.yml`：它们同样引用上述失效 Action，保留只会带来误触发后失败的风险。仓库自此只保留一个发布工作流。
- `RELEASE.md` 重写发布规范：明确唯一工作流、禁用 setup-android、禁止 cron、附件命名、历史签名校验、交付需给完整路径、不虚构验证结果等约束。
- 对外精简日志见 `release-notes/v0.1.4.md`，与客户端「关于 → 更新日志」保持核心内容一致。

## 0.1.3（2026-09-13）

### 查询历史界面

- 修复点击「睁眼/闭眼」隐藏查询历史时，整个查询历史模块在纵向上异常上下移动的问题。
- 根因一：历史标题行原先为 `wrap_content`，行内清空按钮高 36dp、眼睛按钮高 32dp；隐藏历史时清空按钮被置为 `GONE`，标题行高度由 36dp 塌陷为 32dp，导致标题及以下整块内容上移。修复方式：将标题行高度固定为 36dp，行高不再随任何子控件显隐变化。
- 根因二：历史容器与结果容器原先在 `contentRoot` 中同时持有 `layout_weight="1"`，隐藏历史容器会使其权重被剔除，导致父级重新分配剩余高度。修复方式：结果容器改用 `match_parent`，不再与历史容器争抢权重。
- 修复后，历史模块显示期间其权重与高度完全不变，睁眼/闭眼仅切换历史卡片内容的可见性，不触发父容器重新测量分配。
- 查询历史瀑布流占满搜索框下方剩余空间，超出部分可滚动查看完整历史卡片。

### 工程与验证

- 版本号更新为 `versionCode = 6`、`versionName = "0.1.3"`。
- 本地验证：`testDebugUnitTest` 与 `assembleRelease` 通过。
- Release APK 使用历史正式签名证书验证通过。
- 真机验证：用户在已连接设备上确认历史隐藏切换不再出现上下移动。
- 对外精简日志见 `release-notes/v0.1.3.md`，与客户端「关于 → 更新日志」保持核心内容一致。

## 0.1.2（2026-09-09）

### 查询历史

- 新增查询历史功能：仅在用户点击候选词并打开词条详情后记录，不记录单纯输入、候选列表浏览或无结果查询。
- 历史记录持久化保存，最多保留最近 30 条；相同词条重新打开详情时移到最前并更新预览和出处。
- 历史条目点击后直达对应词条详情，并保留词典 ID、文章 offset/size，确保重启后仍能加载完整释义。
- 历史条目采用词条标题 + 词典名首行、释义预览后续行的卡片结构；释义最多展示四行。
- 历史卡片改为双列瀑布流：左右两列独立排列，短卡片下方不为另一列的长卡片保留空白。
- 历史文字采用低饱和度中性色；词典出处使用低饱和浅紫色，与正式查询结果的主题强调色区隔；卡片底色使用 Material 3 主题容器色。
- 查询历史标题旁增加睁眼/闭眼切换：隐藏状态仅隐藏历史条目和清空按钮，标题与闭眼按钮保持可见，状态持久化。

### 查询与返回交互

- 修复逐字输入新查询时候选列表滚动位置未重置的问题；每次输入和异步结果落地后均回到顶部，使逐字输入与一次性输入的首个候选一致。
- 从历史卡片进入详情时，搜索框保持焦点，光标位于词条末尾，清除按钮保持可用，但不自动弹出软键盘。
- 从历史详情使用 Android 返回键或全面屏返回手势时，清空搜索框、清空候选列表并回到首页，避免详情消失后残留无法继续查询的文本。
- 点击搜索框清除按钮后，自动聚焦并拉起键盘，方便立即输入新词条。

### 工程与验证

- 继续兼容 Android API 24+、Material 3 动态主题及深色模式。
- 沿用 v0.1.1 的词典优先级排序、禁用词典过滤、Wi-Fi 传词典和大词典稳定性改进。
- 本地验证：`testDebugUnitTest` 与 `assembleRelease` 通过。
- Release APK 使用历史正式签名证书验证通过。
- 本版本对外日志草案见 `release-notes/v0.1.2.md`，已按用户确认文案同步；待提交后使用 GitHub Actions 在北京时间 12:00（UTC 04:00）构建并发布。

## 0.1.1（2026-09-08）

### 词典优先级

- 词典管理列表每本词典前增加浅色三横杠拖动手柄。
- 长按拖动手柄即可上下移动词典，使用 `ItemTouchHelper` 实现拖动排序。
- 排序结果持久化到 `filesDir/dicts_meta.json` 的 `order` 字段，重启后保留。
- 查询引擎读取启用词典的管理顺序，并在匹配等级相同的情况下按该顺序排序展示结果。
- 未启用词典继续由 `listEnabled()` 过滤，即使其优先级排在最前，也不会出现在查询结果中。
- 保留原有启用/停用、删除、导入及预热逻辑。

### 查询键盘交互

- 候选结果 `RecyclerView` 开始上下移动时自动隐藏输入法键盘。
- 输入框仍可继续编辑；点击候选词、清除和详情页面的原有键盘行为不变。
- 目的：滑动浏览候选结果时避免软键盘遮挡列表内容。

### 界面细节

- 词典管理页 Wi-Fi 入口继续增加右侧内边距，降低贴近屏幕边缘导致的误触风险。
- 拖动手柄使用低对比度浅色，保持与词典卡片和现有 Material 3 界面一致。

### 兼容与验证

- 版本号：versionCode 4，versionName 0.1.1。
- 继续使用历史 release keystore，正式包可覆盖 v0.1.0。
- 现有词典元数据中没有 `order` 时使用兼容默认顺序，并在用户排序后写入新字段。
- 使用 GitHub Actions 云端构建并发布正式 APK，历史签名证书校验通过。
