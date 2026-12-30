# AI 使用说明（AI_USAGE）

## 使用的 AI 工具

- **妙手（CatPaw 桌面 AI 助手，v2026.1203.1751）**：单个对话内由编码智能体完成需求阅读、编码、测试、浏览器走查与文档撰写。用到的能力：读文件/写文件、PowerShell 终端、内置浏览器自动化（`paw browser-action`）、以及联网下载构建工具。
- 未使用代码补全插件、未使用其他代码生成服务；所有代码在本次对话中直接写入仓库。

## 任务推进方式

1. 读取 `开发一个包含前端.docx` 需求，拆成「上传 → 后端校验 → 展示/筛选 → 下载 → 历史 → 测试/文档」六块，并确认硬约束（Java 后端、SQLite 持久化、验收 ≤1000 条、前端走真实接口）。
2. 环境探测：`java -version` 只有 JRE、PATH 中没有 Maven、curl 因证书吊销检查失败。逐项排查后把 Maven 3.9.9 放到 `.tools/`（不提交），`JAVA_HOME` 指向本机 JDK 8。
3. 先实现校验核心（`CsvParser` + `RosterValidator`），用单元测试把题目统一验收样例（6 / 3 / 3）逐条锁死；再实现历史/下载接口与集成测试；最后做前端和浏览器走查。
4. 每一步以可复核的证据收尾：`mvn test` 输出、真实进程的 HTTP 响应、浏览器页面 DOM 文本、重启进程后的复查结果。没有证据支持的功能不写进「已完成」。

## 关键交互与真实排错记录

### 1) 环境问题：只有 JRE、没有 Maven（真实报错）

```
$ mvn -version
mvn: The term 'mvn' is not recognized as a name of a cmdlet...
$ java -version
java version "1.8.0_491"  (C:\Program Files\Java\jre1.8.0_491)
$ mvn -B -f backend/pom.xml -DskipTests compile
[ERROR] No compiler is provided in this environment. Perhaps you are running on a JRE rather than a JDK?
```

处理：发现同目录另有 `C:\Program Files\Java\jdk1.8.0_491\bin\javac.exe`（`javac 1.8.0_491`），编译时把 `JAVA_HOME` 指向它即通过；Maven 中央仓库最初用 `Invoke-WebRequest`/`curl` 超时，加 `--ssl-no-revoke` 后确认可达（`maven:200`、`npm:200`），从中央仓库下载 Maven 3.9.9 到 `.tools/`，未改动系统配置、未提交该目录。

### 2) 规则与数据的真实错误：首轮 `mvn test` 49 个测试 3 个失败

```
[ERROR] Tests run: 49, Failures: 3, Errors: 0, Skipped: 0
[ERROR]   RestartPersistenceTest.historySurvivesFullContextRestart:47 SQLite 数据文件应已落盘 ==> expected: <true> but was: <false>
[ERROR]   RosterValidatorTest.invalidRecordDoesNotOccupyEmail:185 expected: <2> but was: <1>
[ERROR]   RosterValidatorTest.mixedIssuesFileProducesExpectedResult:342 expected: <[1, 4, 7, 10, 12]> but was: <[1, 4, 7, 9, 10]>
```

逐条对照需求第 3 节与代码定位：

- `RestartPersistenceTest`：用 `SpringApplicationBuilder.properties(...)` 传 `app.db.path`，它是**默认属性**，优先级低于 `application.yml`，数据实际写到了 `backend/data/app.db`。改为命令行参数 `--app.db.path=...` 后通过。
- `invalidRecordDoesNotOccupyEmail`：测试预期写错。样例中第 1 条姓名空、第 2 条合格并占用邮箱、第 3 条格式错、第 4 条重复，合格数应为 1 而不是 2，修正测试预期。
- `mixedIssuesFileProducesExpectedResult`：样例数据写错。该文件表头顺序是 `department,name,email`，第 9 条 `,孙八,sunba@example.com` 实际是「部门为空、姓名非空」，因此应为合格。修正 `samples/mixed-issues.csv` 第 9 条为 `孙八,,sunba@example.com`。

另外两处是 AI 自己发现并修正的失误，一并记录：

- **去重规则实现缺陷**：初版在邮箱格式通过后就登记去重，导致「姓名缺失但邮箱格式正确」的记录也占用邮箱并可能被判重复。写千条数据测试（第 50 条姓名空、邮箱与第 49 条相同）时发现实现会多报一条重复错误，与「排除必填或格式不合格的记录后，对剩余记录按邮箱去重」不符；改为 `if (errors.isEmpty()) { 去重 }`，由 `thousandRecordFileIsFullyValidated` 等用例覆盖。
- **错误地以为改了样例**：第一次修改 `mixed-issues.csv` 时 `string_replace` 因 `,孙八,sunba@example.com` 出现两处而失败，但流水线里紧接着跑了测试，出现「修了还失败」；重新读取文件、用上下文唯一匹配才真正改对（第二轮 `Tests run: 49, Failures: 1` → 修正后 `Tests run: 49, Failures: 0`）。

### 3) 运行与浏览器自动化中的真实工具问题

- 后台方式启动 `java -jar` 被 2 分钟超时终止（日志已打印 `Started CsvValidatorApplication`，随后端口拒绝连接）；改用 `Start-Process` 独立进程并记录 PID，重启验证时才真正杀掉/拉起进程。
- PowerShell 下 `-Dfile.encoding=UTF-8` 被拆参，java 报 `错误: 找不到或无法加载主类 .encoding=UTF-8`，去掉该参数（代码内所有读写都显式指定 UTF-8）。
- 浏览器自动化 `upload` 传单字符串路径得到 `"uploaded": 0`，改为数组形式 `"files":["..."]` 后 `"uploaded": 1`，页面随即出现统计与表格。
- `download` 动作报 `Downloaded file not found at expected path`（工作区路径含中文，属工具限制）；改为在页面上下文 `fetch` 下载 URL，核对 `200`、`text/csv;charset=UTF-8`、`attachment; filename="valid.csv"`，并逐字符比对正文。
- `viewport` 动作报 `Socket closed by daemon`，无法把预览面板调到宽屏，因此 ≥960px 的双栏布局未做截图验证，已如实写入 README「已知问题」。

## 我如何检查结果 / 做了哪些验收

- **自动化测试**：`mvn test` → 49 个测试全部通过（解析器 10、CSV 序列化 3、校验规则 23、接口集成 12、重启持久化 1）。测试里既用内联 CSV 也直接读仓库 `samples/` 文件，预期值逐条写明。
- **对照需求而非只看测试**：统一验收样例的每一条（第 3 条重复、第 4 条姓名空、第 5 条格式错、第 6 条 `孙七,实习` 完整保留）在单元测试、接口测试与浏览器页面三处分别核对过。
- **真实浏览器走查**：上传 `sample.csv` → 统计 6/3/3 → 筛选「不合格」只剩 3、4、5 行、筛选「合格」只剩 1、2、6 行 → 打开历史详情 → 4 类异常文件各自出现可读提示且历史条目数不变 → `mixed-issues.csv` 12/5/7 且第 8 条同时显示两条错误 → `with-bom.csv` 6/3/3 → `only-header.csv` 0/0/0 → 中文文件名 → `large-1000.csv` 1000/880/120。
- **重启验收**：`Stop-Process` 杀掉进程、确认端口关闭、重新启动后刷新页面，历史 6 条仍在且倒序正确；打开 `sample.csv` 历史详情为 6/3/3；重启后重新请求两类下载，内容与重启前逐字节一致。
- **诚实记录边界**：宽屏布局目视验证、浏览器「另存为」的文件落盘两项未能完成，原因与已验证到的程度写在 README 第 10 节，不当作已验证项。

## 页面截图（真实运行截取）

校验结果 + 错误提示 + 历史列表（上传 `gbk-encoding.csv` 失败后）：

![校验结果、错误提示与历史列表](docs/screenshots/01-upload-result-and-error.png)

重启服务后从历史列表打开 `sample.csv` 的详情（结果区标记「历史记录 #1」）：

![重启后打开历史详情](docs/screenshots/02-history-detail-after-restart.png)

## 脱敏说明

本文档与仓库不包含任何密钥、Token、Cookie 或完整聊天记录；仅引用命令输出与页面状态，本地路径信息限于构建说明所需。
