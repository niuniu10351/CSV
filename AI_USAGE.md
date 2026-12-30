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

- **自动化测试**：首轮 `mvn test` → 49 个测试全部通过（解析器 10、CSV 序列化 3、校验规则 23、接口集成 12、重启持久化 1）；第二轮按测试报告修复后为 67 个（见下文）。测试里既用内联 CSV 也直接读仓库 `samples/` 文件，预期值逐条写明。
- **对照需求而非只看测试**：统一验收样例的每一条（第 3 条重复、第 4 条姓名空、第 5 条格式错、第 6 条 `孙七,实习` 完整保留）在单元测试、接口测试与浏览器页面三处分别核对过。
- **真实浏览器走查**：上传 `sample.csv` → 统计 6/3/3 → 筛选「不合格」只剩 3、4、5 行、筛选「合格」只剩 1、2、6 行 → 打开历史详情 → 4 类异常文件各自出现可读提示且历史条目数不变 → `mixed-issues.csv` 12/5/7 且第 8 条同时显示两条错误 → `with-bom.csv` 6/3/3 → `only-header.csv` 0/0/0 → 中文文件名 → `large-1000.csv` 1000/880/120。
- **重启验收**：`Stop-Process` 杀掉进程、确认端口关闭、重新启动后刷新页面，历史 6 条仍在且倒序正确；打开 `sample.csv` 历史详情为 6/3/3；重启后重新请求两类下载，内容与重启前逐字节一致。
- **诚实记录边界**：首轮未能完成的两项是「宽屏布局目视验证」（环境限制，仍未完成）与「浏览器另存为的文件落盘」（首轮自查用页面内 `fetch` 校验下载响应；第二轮已由 QA 测试报告实测确认落盘 `valid.csv` 129 字节、`invalid.csv` 203 字节），详见 README 第 10 节。

## 页面截图（真实运行截取）

校验结果 + 错误提示 + 历史列表（上传 `gbk-encoding.csv` 失败后）：

![校验结果、错误提示与历史列表](docs/screenshots/01-upload-result-and-error.png)

重启服务后从历史列表打开 `sample.csv` 的详情（结果区标记「历史记录 #1」）：

![重启后打开历史详情](docs/screenshots/02-history-detail-after-restart.png)

## 第二轮：按测试报告修复缺陷（D-01～D-08）

输入是需求方 QA 的《测试报告》（8 个确认缺陷：一般 2、轻微 6）。逐条对应处理：

| 缺陷 | 修改 | 验证证据 |
| --- | --- | --- |
| D-01 非 .csv 文件可直接上传、图片误报编码错误 | `HistoryController` 按扩展名校验（忽略大小写，后端兜底）；`RosterValidator.decodeUtf8` 先探测 NUL 字节，二进制内容报「不是有效的文本」；`@PostMapping` 增加 `consumes=multipart/form-data` | `名单.txt`/`photo.png` → 400「仅支持上传 .csv 文件…」；`fake.csv`（PNG 字节）→ 400「文件内容不是有效的文本…」；`sample-upper.CSV` → 201 |
| D-02 默认端口 8088 与 README 8080 不一致 | 工作区已有的 `application.yml` 改回 `${SERVER_PORT:8080}` 并提交；重建 jar | 不传 `--server.port` 直接 `java -jar` → 8080 的 `/` 与 `/api/history` 均 200 |
| D-03 恰好 10MB 被拒 | `max-request-size` 10MB → 12MB（文件仍限 10MB），为 multipart 开销留余量 | 10,485,760 字节的 CSV → 201（约 2.75s）；10MB+1 字节 → 400「文件过大…」 |
| D-04 不支持方法返回 500、未知路径错误结构不统一 | `GlobalExceptionHandler` 新增 405/415/406/缺参处理；新增 `ApiErrorController` 统一容器级错误为 `{"message"}` | `POST /api/history` → 405「不支持的请求方法：POST，该接口仅支持 GET」；`GET /api/not-exists` → 404「接口或资源不存在：/api/not-exists」；`POST /api/uploads`（JSON）→ 415 |
| D-05 引号前后空格导致整份文件失败、提示难定位 | `CsvParser` 容忍引号前后的空格/制表符（丢弃格式空白），错误消息带上「第 N 行第 M 个字段」与常见成因 | `spaced-quotes.csv` → 201（2/2/0）；单测断言「第 2 行第 1 个字段」「第 1 行第 2 个字段」等 |
| D-06 上传失败后旧结果仍标「本次上传」 | 前端新增 `staleResult`：失败且已有旧结果时徽标改「上一次成功结果 #id」+ 黄色提示条，且不再重置筛选；成功/打开历史后恢复 | 页面失败后 `badge=上一次成功结果 #4`、提示条出现；再上传 `mixed-issues.csv` 后 `badge=本次上传 #5`、提示条消失 |
| D-07 含分隔符的全空白行规则待确认 | 保持现有行为（`,,`、`,, `、` , ` 属于数据行）并写入 README 第 5 节；补充 ` , ` 行单测 | `rowWithOnlySeparatorsAndSpacesIsStillValidated`：总数 3、第 2 条报两项必填错误 |
| D-08 README 推送状态/已验证范围过期 | 更新第 9、10 节：origin 地址与已推送到的提交、下载落盘已由 QA 实测、本轮提交待 push | 文档核对 |

附带处理的观察项：O-01（纯空白文件提示改为「文件中缺少有效表头」）、O-03/O-04/O-08（表头与字段约定、引号内 CRLF 保留、历史不存在文案「记录不存在或已被清理」均写入 README 第 5 节）。

**检查方式与真实排错**：改动后先跑 `mvn test` → `Tests run: 67, Failures: 0, Errors: 0`（新增 `HttpErrorContractTest` 用随机端口 + 真实 Tomcat 验证 404/405/415/400 的 `{"message"}` 结构，因为 MockMvc 不会走 `/error` 错误页转发）；再 `npm run build` + `mvn -DskipTests package`，用临时实例（`:18080` + `.tools/verify/app.db`）逐项发真实请求、用浏览器自动化检查徽标变化。实际踩到的问题：`mvn package` 报 `Unable to rename csv-validator-1.0.0.jar to .original`——旧的自查进程占用 jar，停掉自己启动的进程（PID 6152）后重新打包成功；编辑 README 时误把「拒绝」打成了「拒绍」，用 grep 找出 2 处并修正。

![](docs/screenshots/03-stale-result-after-failure.png)

上传 `empty.csv` 失败后：顶部是失败原因，结果区徽标变为「上一次成功结果 #4」并带黄色提示条（旧结果仍可参考，但不再被误认为本次上传）。

## 脱敏说明

本文档与仓库不包含任何密钥、Token、Cookie 或完整聊天记录；仅引用命令输出与页面状态，本地路径信息限于构建说明所需。
