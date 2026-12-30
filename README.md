# 人员名单 CSV 校验工具

一个本地单用户场景的小型 Web 应用：上传人员名单 CSV，由**后端**解析并校验（必填、邮箱格式、重复邮箱），页面展示统计与逐条结果，支持筛选、下载 `valid.csv` / `invalid.csv`，并把每一次成功解析的上传记录持久化到 SQLite，服务重启后仍可查看历史详情与重新下载。

- 后端：Java 8 + Spring Boot 2.7.18 + Spring JDBC + SQLite（`sqlite-jdbc` 3.45.3.0）
- 前端：Vue 3 + Vite 5（构建产物由 Spring Boot 作为静态资源托管，单进程单端口）
- 仓库结构：前后端同仓库（`backend/`、`frontend/`、`samples/`、`docs/`）

---

## 1. 环境版本

本次开发与验证实际使用的版本：

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| JDK | Oracle JDK 1.8.0_491（`C:\Program Files\Java\jdk1.8.0_491`） | 需要 **JDK**（含 `javac`），仅 JRE 不足以编译；Boot 2.7 也兼容 JDK 11/17 |
| Maven | Apache Maven 3.9.9 | 本机 PATH 中原本没有 Maven，开发时下载到 `.tools/apache-maven-3.9.9`（已 gitignore），新环境用任意 Maven 3.6+ 即可 |
| Node.js | v24.18.0 | 仅构建前端需要 |
| npm | 11.16.0 | npm registry 使用 `https://registry.npmmirror.com` |
| 浏览器 | Chrome（妙手内置预览） | 用于手工走查 |

## 2. 安装与启动

> 以下命令默认在仓库根目录执行。**前端必须先构建**：`vite build` 会把产物输出到 `backend/src/main/resources/static/`，随后 Spring Boot 打包/运行时即可同时提供页面与 `/api/**` 接口。

### 2.1 构建前端

```bash
cd frontend
npm install
npm run build          # 产物输出到 backend/src/main/resources/static/
cd ..
```

### 2.2 运行后端测试

```bash
cd backend
mvn test               # 67 个自动化测试，约 10 秒（首次需下载依赖）
cd ..
```

### 2.3 启动应用（二选一）

```bash
# 方式 A：直接运行（开发态，需已执行 2.1）
cd backend
mvn spring-boot:run
cd ..

# 方式 B：打包成可执行 jar 后运行（需已执行 2.1）
cd backend
mvn -DskipTests package
java -jar target/csv-validator-1.0.0.jar        # 默认监听 8080，可用 --server.port=xxxx 覆盖
cd ..
```

> 默认端口为 **8080**（`backend/src/main/resources/application.yml` 中 `server.port: ${SERVER_PORT:8080}`，与第 2.4 节访问地址一致）；如需改端口：`SERVER_PORT=9090 java -jar ...` 或追加 `--server.port=9090`。

### 2.4 访问地址

- 前端页面：<http://localhost:8080/>
- 接口根路径：<http://localhost:8080/api>

### 2.5 前端开发模式（可选）

```bash
# 终端 1：后端（8080）
cd backend && mvn spring-boot:run
# 终端 2：Vite 开发服务器（5173，/api 代理到 8080）
cd frontend && npm run dev
# 访问 http://localhost:5173
```

### 2.6 数据库初始化与配置

- 首次启动时 `DataSourceConfig` 会自动创建 SQLite 数据文件所在目录，Spring 执行 `backend/src/main/resources/schema.sql` 建表（全部是 `CREATE TABLE/INDEX IF NOT EXISTS`，幂等，每次启动都会执行）。
- 数据文件默认路径：`./data/app.db`（**相对启动进程的工作目录**）。例如在仓库根目录执行 `java -jar backend/target/csv-validator-1.0.0.jar`，数据文件在 `./data/app.db`；在 `backend/` 下执行 `mvn spring-boot:run`，则在 `backend/data/app.db`。
- 可覆盖的配置：

| 配置项 | 环境变量 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `server.port` | `SERVER_PORT` | `8080` | HTTP 端口 |
| `app.db.path` | `APP_DB_PATH` | `./data/app.db` | SQLite 文件路径；也可用 `--app.db.path=...` 命令行参数覆盖 |

表结构：

```sql
upload_history(id, filename, uploaded_at, total_count, valid_count, invalid_count, file_size)
validation_record(id, history_id, row_no, name, email, department, valid, errors)  -- errors 为 JSON 字符串数组
```

历史只保存**解析后的明细**，不保存原始上传文件；下载结果由明细重新生成，因此重启后仍可下载。

### 2.7 日志与关键节点

- 日志使用 SLF4J + Logback（Spring Boot 默认），根级别 `INFO`，输出到控制台（IDE 控制台 / 终端）；需要落盘时启动命令追加 `--logging.file.name=./data/app.log` 即可。
- 日志只记录文件名、大小、条数、历史 id 等元数据，**不输出姓名、邮箱**等个人数据。同一次上传的日志可以用线程名（Tomcat 工作线程）串成链路。
- 关键节点一览：

| 节点 | 级别 | 位置 | 典型日志 |
| --- | --- | --- | --- |
| 收到上传请求 | INFO | `HistoryController#upload` | `收到上传请求：filename=sample.csv，contentType=…，大小=220 字节` |
| 上传被拒绝（非 .csv / 空文件 / 超大） | WARN | `HistoryController#upload`、`GlobalExceptionHandler` | `上传被拒绝：文件类型不支持，filename=名单.txt，contentType=…`；`上传被拒绝（400）：文件超过大小限制` |
| 开始 / 完成校验 | INFO | `RosterValidator` | `开始校验 CSV：文件大小 220 字节`；`校验完成：总记录 6 条，合格 3 条，不合格 3 条（忽略空行 0 行，文件 172 字符）` |
| 校验失败原因 | WARN | `RosterValidator` | `校验失败：表头缺少必需列 [department]，实际表头 [name, email]`、`校验失败：文件不是有效的 UTF-8 编码…` |
| 校验通过、写库 | INFO | `HistoryService#validateAndSave` | `校验通过，准备写入历史：…`；`历史记录已保存：id=1，文件名=sample.csv，明细=6 条，上传时间=…` |
| 上传处理结果 | INFO | `HistoryController#upload` | `上传处理成功：历史 id=1，文件名=sample.csv，总记录=6，合格=3，不合格=3` |
| 历史查询 | INFO / WARN | `HistoryController` / `HistoryService` | `查询历史列表：返回 6 条`；记录不存在时 `查询历史详情失败：记录不存在，id=999` |
| 结果下载 | INFO | `HistoryController#download` / `HistoryService#export*` | `收到下载请求：历史 id=1，类型=valid` → `导出 valid.csv：历史 id=1，数据行 3 条（另含表头 1 行），101 字符` → `下载响应已生成：…，129 字节` |
| 请求被拒绝 / 未预期异常 | WARN / ERROR | `GlobalExceptionHandler` | `请求被拒绝（400）：…`、`资源不存在（404）：…`、`请求方法不支持（405）：…`；未预期异常打印完整堆栈 |
| 容器级错误（未知路径 404、静态资源不存在等） | INFO / ERROR | `ApiErrorController` | `容器级错误响应：status=404，uri=/api/not-exists，message=接口或资源不存在：/api/not-exists`；5xx 用 ERROR 并带堆栈 |
| 调试细节 | DEBUG | `CsvParser` / `RosterValidator` / `HistoryService` / `DataSourceConfig` | 解析记录数、表头列映射、详情查询条数、SQLite 初始化参数等；默认不输出，可用 `--logging.level.com.example.csvvalidator=DEBUG` 打开 |

一次成功上传 + 一次失败上传的真实日志（2026-12-30 实测，节选）：

```text
INFO ... HistoryController       : 收到上传请求：filename=sample.csv，contentType=application/octet-stream，大小=220 字节
INFO ... HistoryService          : 处理上传：原始文件名=sample.csv，入库文件名=sample.csv，大小=220 字节
INFO ... RosterValidator         : 开始校验 CSV：文件大小 220 字节
INFO ... RosterValidator         : 校验完成：总记录 6 条，合格 3 条，不合格 3 条（忽略空行 0 行，文件 172 字符）
INFO ... HistoryService          : 校验通过，准备写入历史：文件名=sample.csv，总记录=6，合格=3，不合格=3
INFO ... HistoryService          : 历史记录已保存：id=1，文件名=sample.csv，明细=6 条，上传时间=2026-12-30T21:03:57.711+08:00
INFO ... HistoryController       : 上传处理成功：历史 id=1，文件名=sample.csv，总记录=6，合格=3，不合格=3
INFO ... HistoryController       : 收到上传请求：filename=missing-column.csv，contentType=application/octet-stream，大小=63 字节
WARN ... RosterValidator         : 校验失败：表头缺少必需列 [department]，实际表头 [name, email]
WARN ... GlobalExceptionHandler  : 请求被拒绝（400）：CSV 缺少必需列：department；表头必须包含 name、email、department 三列（区分大小写，列顺序不限）
```

> 日志编码沿用 JVM 平台默认（中文 Windows 上为 GBK），在 IDE 控制台和系统终端中显示正常；若重定向到文件，请用与平台一致的编码打开。

## 3. 目录结构

```
.
├── README.md
├── AI_USAGE.md
├── samples/                         # 题目统一验收样例 + 自补充测试数据
├── docs/screenshots/                # 页面走查截图
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/example/csvvalidator/
│       │   ├── CsvValidatorApplication.java
│       │   ├── config/DataSourceConfig.java      # SQLite 数据源、建目录、外键与忙等待
│       │   ├── csv/CsvParser.java                # RFC 4180 风格解析（引号、转义、跨行）
│       │   ├── csv/CsvWriter.java                # CSV 序列化（转义规则）
│       │   ├── validation/RosterValidator.java   # 校验核心（唯一的业务规则实现处）
│       │   ├── validation/ValidationRecord.java  # 单条结果
│       │   ├── validation/ValidationResult.java  # 整体结果与统计
│       │   ├── service/HistoryService.java       # 校验 + 持久化 + 导出 CSV
│       │   └── web/                              # HistoryController（REST 接口）、GlobalExceptionHandler（统一异常）、
│       │                                         # ApiErrorController（容器级错误统一 JSON）
│       ├── main/resources/{application.yml, schema.sql}
│       └── test/java/...                         # 67 个自动化测试（含真实 HTTP 错误契约测试）
└── frontend/
    ├── package.json / vite.config.js / index.html
    └── src/
        ├── App.vue                               # 状态编排（当前结果、历史、筛选、错误）
        ├── api.js                                # 仅调用真实后端接口，前端不做校验逻辑
        ├── style.css
        └── components/{UploadPanel,ResultPanel,HistoryPanel}.vue
```

## 4. 接口一览

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/uploads` | `consumes=multipart/form-data`，字段名 `file`。成功 `201` + 历史详情（含逐条明细）；失败 `400` + `{"message": "用户可读原因"}`，**不写历史**；非 multipart 请求返回 `415` |
| `GET` | `/api/history` | 历史列表，按时间倒序，字段：`id, filename, uploadedAt, total, validCount, invalidCount, fileSize` |
| `GET` | `/api/history/{id}` | 历史详情：统计 + `records[]`（`rowNo, name, email, department, valid, errors[]`），不存在返回 `404` |
| `GET` | `/api/history/{id}/download/valid` | 下载 `valid.csv`（`Content-Disposition: attachment; filename="valid.csv"`） |
| `GET` | `/api/history/{id}/download/invalid` | 下载 `invalid.csv` |

错误响应统一为 `{"message": "..."}` 并配合正确状态码：`400` 校验/参数错误、`404` 记录或接口不存在、`405` 方法不支持（`message` 中附可用方法）、`415` 请求内容类型不支持、`406` 无法满足 Accept、`500` 仅用于未预期的服务端异常；未知路径也返回同结构的 404（见 `ApiErrorController`）。

## 5. 数据规则与实现约定

严格按需求文档第 3 节实现，以下是落地时的明确约定（均为可复核的实现细节）：

**文件类型与大小**

1. 仅接受扩展名为 `.csv` 的上传（大小写不敏感，如 `名单.CSV` 可以）；其他扩展名一律拒绝并返回 400「仅支持上传 .csv 文件，当前文件为「名单.txt」，请将文件另存为 .csv 后重试」，不写历史。前端 `accept=".csv"` 只约束文件选择框，**后端按扩展名兜底**（拖拽与直接调接口同样拦住）。
2. 扩展名是 `.csv` 但内容明显不是文本（含 NUL 字节，如图片、压缩包）时返回 400「文件内容不是有效的文本（疑似图片或其他二进制文件），请上传 UTF-8 编码的 CSV 文件」，而不是误报编码错误。
3. 单个文件上限 **10MB**：`spring.servlet.multipart.max-file-size=10MB`，恰好 10,485,760 字节的文件可以上传；`max-request-size=12MB` 为 multipart 边界/头部留出余量。超过 10MB 的文件返回 400「文件过大，单个文件不能超过 10MB」。

**解析与编码**

1. 文件按 UTF-8 **严格解码**（非法字节序列直接报错，不会产出乱码数据），允许文件开头带 UTF-8 BOM。零字节文件、仅含 BOM 的文件 → 400「文件内容为空，请上传包含表头和数据的 CSV 文件」；非空的纯空白文件（有内容但没有表头行）→ 400「文件中缺少有效表头：未找到表头行，请检查文件内容后重新上传」。
2. 自实现 RFC 4180 风格解析器：支持引号包裹的逗号、`""` 转义、引号内换行、LF/CRLF/CR 换行。解析失败时返回 400，消息精确到行与字段，例如「CSV 解析失败：第 2 行第 1 个字段的引号未闭合」「…第 2 行第 1 个字段中出现未转义的引号（字段内容含逗号时请用双引号包裹整个字段）」「…第 2 行第 1 个字段的引号闭合后存在多余字符（结束引号后只能跟逗号或换行）」。
3. 引号字段前后允许有多余的空格/制表符（Excel 手工编辑、复制粘贴常见）：` "孙七,实习",next`、`"张三" ,next` 都能正常解析，引号前后的空白视为格式字符丢弃；引号内的空白与换行原样保留（引号内 CRLF 不做规范化，作为字段内容保存）。引号闭合后若还跟着非空白字符（如 `"张三" x`）仍报语法错误。
4. 全空白行的定义：解析后只有 **1 个字段**且该字段全为空白（空格/制表符/全角空格等）的物理行 → 视为空行忽略；**只要出现分隔符就属于数据行**，如 `,,`、`,, `、` , `（2 个全空白字段）都会参与校验并占用记录序号（报「姓名不能为空」「邮箱不能为空」）。仅含 `""` 的物理行同样按空行忽略。
5. 表头：取第一条非空行，**列名去除首尾空白后区分大小写**匹配 `name`、`email`、`department`，列顺序不限。三列缺任一列即整体失败并提示缺少哪些列（如 `Name,email,department` 报缺少 `name`；全大写表头同样判缺列；分号分隔文件因缺少三列被拒）；重复列名取第一列；额外列忽略（验收文件不含额外列）。
6. 字段清理：去除首尾空白（含全角空格 `U+3000`、不换行空格等 Unicode 空白），空值与纯空白均视为空；输出与下载保留清理后的内容和邮箱原有大小写；数据行字段数少于表头时缺的字段按空处理（如只有 `张三` 时报邮箱必填），多于表头时多余字段忽略。

**校验顺序与判定**

1. 逐条依次检查：姓名必填 → 邮箱必填 → 非空邮箱格式（正则 `^[^\s@]+@[^\s@]+\.[^\s@]+$`）→ 去重。邮箱为空只报必填错误；姓名与邮箱同时有问题时两条错误都给出；单个字段最多报一条错误。
2. 错误文案：`姓名不能为空`、`邮箱不能为空`、`邮箱格式不正确`、`邮箱与第 N 条记录重复`（N 为首次出现的合格记录序号）。
3. 去重：**仅当姓名必填与邮箱格式都通过**的记录参与去重（符合「排除必填或格式不合格的记录后，对剩余记录按邮箱去重」）；因此这类不合格记录既不占用邮箱、也不会再被判为重复。比较忽略大小写（`toLowerCase(Locale.ROOT)`），保留第一条，后续重复判不合格。
4. 记录序号从表头后的第一条非空数据记录开始记为 1；`total = validCount + invalidCount`；只有表头的文件统计为 0/0/0。
5. `a@@b.com` 这类按给定正则判定为不合格（完全按题目给出的表达式，不做更宽松或更严格的扩展）。

**下载文件格式**

- 编码 UTF-8、**无 BOM**、行分隔符 `\n`；保留表头；字段含逗号/双引号/换行时按 RFC 4180 加引号并把 `"` 写成 `""`（所以第 6 条姓名下载为 `"孙七,实习",sunqi@example.com,研发`）。
- `valid.csv`：表头 `name,email,department`，只含合格记录的三列数据。
- `invalid.csv`：表头 `row_no,name,email,department,errors`，即三列数据之外增加记录序号与全部错误原因；多个错误原因以 `; ` 连接（如 `姓名不能为空; 邮箱不能为空`）。
- 下载文件名固定为 `valid.csv` / `invalid.csv`（不附加历史 id）。

**历史与异常**

- 仅成功解析（含只有表头）的上传才写入历史；任何失败都不写。校验全部在内存完成后才在一个事务里落库。
- 历史列表按自增主键倒序（与上传时间倒序一致，同毫秒内顺序稳定）；`uploadedAt` 为带时区偏移的 ISO-8601 字符串。
- 上传文件名去除路径部分、控制字符与首尾空白后入库，最长保留 200 字符，空名兜底为「未命名.csv」（如 `../../evil.csv` 只保留 `evil.csv`）。
- 错误响应统一为 `{"message": "可读原因"}` 并配合正确状态码：400 校验/参数错误、404 记录不存在、405 方法不支持（附可用方法）、415 媒体类型不支持（上传接口 `consumes=multipart/form-data`）、406 无法满足 Accept、500 未预期服务端异常（记录完整堆栈）。**未知 `/api` 路径**同样返回 404 `{"message": "接口或资源不存在：/api/xxx"}`（由 `ApiErrorController` 替代 Spring 默认错误体 `{"timestamp","status","error","path"}`）。
- 历史记录不存在时的提示：`未找到该历史记录（id=…），记录不存在或已被清理`。

## 6. 测试

### 6.1 执行方式

```bash
cd backend
mvn test
```

### 6.2 测试组成与覆盖场景

| 测试类 | 数量 | 覆盖内容 |
| --- | --- | --- |
| `CsvParserTest` | 15 | 引号内逗号、`""` 转义、引号内换行、CRLF/CR、结尾逗号、空行、空输入、引号未闭合、字段中多余引号、闭合引号后多余字符、错误消息定位到行与字段序号、引号前后空白容错（D-05）、普通字段与引号字段的空白处理 |
| `CsvWriterTest` | 3 | 逗号/引号/换行转义、仅表头输出、多行输出 |
| `RosterValidatorTest` | 26 | 统一验收样例（总计 6 / 合格 3 / 不合格 3，逐条断言错误与清理后字段）、姓名缺失、邮箱缺失、格式错误、多错误并存、邮箱首尾空格、大小写不同重复、第一条无效不占用邮箱、BOM、空行与 `,, ` 行、全角空格清理、引号内逗号、引号前后空白（D-05）、短行、仅表头、列顺序、缺少必需列、表头大小写敏感、空文件/纯空白文件/BOM 文件（区分「文件内容为空」与「缺少有效表头」）、非 UTF-8（GBK）、二进制内容拒绝（D-01）、无法解析、` , ` 行校验（D-07）、混合样例、1000 条边界数据 |
| `HistoryApiTest` | 17 | 真实 Spring 上下文 + 真实 SQLite 文件的接口测试：上传样例统计与明细、混合样例、中文文件名 + BOM、仅表头统计与仅表头下载、1000 条数据、4 类失败上传返回 400 且不产生历史、非 `.csv` 拒绝（D-01，含 `.txt`/`.png` 与无历史）、`.CSV`/`.Csv` 大小写不敏感、`.csv` 二进制内容拒绝、引号前后空白通过接口可校验、`POST /api/history` 返回 405 与统一错误体（D-04）、缺少文件字段、404/非法下载类型、历史倒序与统计、详情与上传一致、两类下载的表头/响应头/逐字节内容、多错误记录的错误拼接 |
| `HttpErrorContractTest` | 5 | 真实 HTTP（随机端口 + 内嵌 Tomcat）验证统一错误契约（D-04）：未知路径 404、方法不支持 405、上传接口非 multipart 415、记录不存在 404、非数字 id 400，均校验 `{"message"}` 结构且不出现默认错误字段 |
| `RestartPersistenceTest` | 1 | 用同一 SQLite 文件先后启动两个全新 Spring 上下文（模拟重启），验证历史列表、详情、两类下载在重启后仍一致 |

样例数据在仓库 `samples/` 下，测试既直接读取这些文件，也使用内联 CSV 字符串；`TestSamples` 兼容在仓库根目录或 `backend/` 目录执行测试。

### 6.3 实际运行结果（2026-12-30，本机；含按测试报告修复后的回归）

```
[INFO] Tests run: 15, Failures: 0, Errors: 0, Skipped: 0 -- CsvParserTest
[INFO] Tests run: 3,  Failures: 0, Errors: 0, Skipped: 0 -- CsvWriterTest
[INFO] Tests run: 26, Failures: 0, Errors: 0, Skipped: 0 -- RosterValidatorTest
[INFO] Tests run: 17, Failures: 0, Errors: 0, Skipped: 0 -- HistoryApiTest
[INFO] Tests run: 5,  Failures: 0, Errors: 0, Skipped: 0 -- HttpErrorContractTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0 -- RestartPersistenceTest
[INFO] Tests run: 67, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

### 6.4 手工页面流程走查（真实浏览器，2026-12-30）

用妙手内置浏览器（`paw browser-action`）对 `http://localhost:8080/` 逐步操作，并以页面快照 / DOM 文本核对结果：

| 步骤 | 操作 | 实际结果 |
| --- | --- | --- |
| 1 | 打开首页 | 显示上传区、空状态占位、空历史列表「暂无历史记录」 |
| 2 | 上传 `samples/sample.csv` | 统计 6 / 3 / 3；表格 6 行：第 1、2、6 条合格，第 3 条「邮箱与第 1 条记录重复」，第 4 条姓名显示占位且错误为「姓名不能为空」，第 5 条「邮箱格式不正确」，第 6 条姓名完整显示 `孙七,实习`；右侧历史新增 1 条 |
| 3 | 点击筛选「不合格」/「合格」 | 分别只剩第 3、4、5 条 / 第 1、2、6 条 |
| 4 | 点击历史条目重新打开 | 结果区标记「历史记录 #1」，数据与上传后一致 |
| 5 | 校验下载接口（页面内 `fetch` 下载 URL） | 两个下载均 `200`、`text/csv;charset=UTF-8`、`attachment; filename="valid.csv"` / `"invalid.csv"`，正文与预期逐字符一致（含表头、引号转义、`; ` 连接的多错误） |
| 6 | 依次上传 `empty.csv`、`missing-column.csv`、`unclosed-quote.csv`、`gbk-encoding.csv` | 页面红色提示分别为「文件内容为空，请上传包含表头和数据的 CSV 文件」「CSV 缺少必需列：department；…」「CSV 解析失败：第 2 行的引号未闭合」「文件不是有效的 UTF-8 编码，无法解析，请将文件另存为 UTF-8 编码后重试」；历史条目数保持不变 |
| 7 | 上传 `mixed-issues.csv` | 统计 12 / 5 / 7；第 8 条（`,, `）同时显示「姓名不能为空」「邮箱不能为空」两条错误；错误提示条被清除 |
| 8 | 上传 `with-bom.csv` | 统计 6 / 3 / 3 |
| 9 | 上传 `only-header.csv` | 统计 0 / 0 / 0，表格区提示「文件中没有数据记录（仅包含表头）」 |
| 10 | 上传中文名文件 `人员名单-测试.csv` | 文件名在结果区与历史中正确显示为 `人员名单-测试.csv` |
| 11 | 上传 `large-1000.csv` | 统计 1000 / 880 / 120，表格渲染 1000 行 |
| 12 | **杀掉进程并重新启动**服务后刷新页面 | 历史列表仍有 6 条且倒序（`large-1000.csv` → `sample.csv`）；点击 `sample.csv` 打开详情为 6 / 3 / 3、6 行；重启后再次请求两类下载，正文与重启前一致 |

**第二轮：按测试报告修复后的回归（2026-12-30 21:12–21:17，临时实例 `:18080` + 临时库，不影响既有历史）**

| 步骤 | 操作 | 实际结果 |
| --- | --- | --- |
| 13 | 上传 `名单.txt`（内容合法的 CSV，仅扩展名不同）与 `photo.png` | 均 `400`「仅支持上传 .csv 文件，当前文件为「名单.txt」…」，不写历史（D-01） |
| 14 | 上传 `sample-upper.CSV` | `201`，统计 6 / 3 / 3（扩展名大小写不敏感） |
| 15 | 上传内容为 PNG 字节的 `fake.csv` | `400`「文件内容不是有效的文本（疑似图片或其他二进制文件），请上传 UTF-8 编码的 CSV 文件」（D-01） |
| 16 | 上传纯空白文件 `whitespace.csv` | `400`「文件中缺少有效表头：未找到表头行，请检查文件内容后重新上传」（O-01） |
| 17 | 上传引号前后带空格的 `spaced-quotes.csv`（行内容为 ` "孙七,实习" ,sunqi@example.com,研发`、`"张三" ,zhangsan@example.com,测试`） | `201`，统计 2 / 2 / 0（D-05） |
| 18 | 上传恰好 10MB（10,485,760 字节）的 `big-10mb.csv`，再上传 10MB+1 字节的 `big-over-10mb.csv` | 10MB 文件 `201`（283,398 条记录，约 2.75s）；10MB+1 字节 `400`「文件过大，单个文件不能超过 10MB」（D-03） |
| 19 | 真实 HTTP 请求 `POST /api/history`、`DELETE /api/uploads`、`GET /api/not-exists`、`GET /api/history/abc`、`POST /api/uploads`（`Content-Type: application/json`） | 分别为 `405`「不支持的请求方法：POST，该接口仅支持 GET」、`405`「…仅支持 POST」、`404`「接口或资源不存在：/api/not-exists」、`400`「请求参数格式不正确：id」、`415`「不支持的请求内容类型：application/json，上传文件请使用 multipart/form-data」；响应体均为 `{"message": ...}`（D-04） |
| 20 | 页面先上传 `sample.csv` 成功（“本次上传 #4”，6 / 3 / 3），再拖入 `名单.txt` 与 `empty.csv` 分别失败 | 两次失败后结果区仍为 6 / 3 / 3，但徽标变为「上一次成功结果 #4」（琥珀色）并出现提示条「本次上传失败，下面仍然是上一次成功上传的结果（#4），仅供参考…」，顶部同时给出失败原因（D-06）；随后上传 `mixed-issues.csv` 成功，徽标恢复「本次上传 #5」、提示条消失、统计 12 / 5 / 7 |
| 21 | 不传 `--server.port`、直接 `java -jar backend/target/csv-validator-1.0.0.jar` 启动 | 默认监听 `8080`：`/` 返回 200、`/api/history` 返回 200，与 README 2.3/2.4 一致（D-02） |

截图见 [docs/screenshots/01-upload-result-and-error.png](docs/screenshots/01-upload-result-and-error.png)（校验结果 + 错误提示 + 历史）、[docs/screenshots/02-history-detail-after-restart.png](docs/screenshots/02-history-detail-after-restart.png)（重启后打开历史详情）与 [docs/screenshots/03-stale-result-after-failure.png](docs/screenshots/03-stale-result-after-failure.png)（上传失败后旧结果标注为「上一次成功结果」）。

## 7. 样例与测试数据（`samples/`）

| 文件 | 用途 | 预期 |
| --- | --- | --- |
| `sample.csv` | 题目统一验收样例（原样保存，第 3 条邮箱两侧有空格，第 6 条姓名含引号内逗号） | 总计 6，合格 3（第 1、2、6 条），不合格 3（第 3 条重复、第 4 条姓名空、第 5 条邮箱格式错误） |
| `mixed-issues.csv` | 自补充：表头顺序打乱（`department,name,email`）、空行、`,, `、引号内逗号部门、邮箱两侧空格、大小写重复、第一条无效不占用邮箱等 | 总计 12，合格 5（第 1、4、7、10、12 条），不合格 7（第 2、3、5、6、8、9、11 条） |
| `only-header.csv` | 只有表头 | 成功，统计 0 / 0 / 0，下载均为仅表头 |
| `missing-column.csv` | 缺少 `department` 列 | 失败：「缺少必需列」 |
| `empty.csv` | 0 字节空文件 | 失败：「文件内容为空」 |
| `unclosed-quote.csv` | 引号未闭合 | 失败：「CSV 解析失败：第 2 行第 1 个字段的引号未闭合」 |
| `gbk-encoding.csv` | GBK 编码（非 UTF-8） | 失败：编码错误提示 |
| `with-bom.csv` | `sample.csv` 前加 UTF-8 BOM | 与 `sample.csv` 结果相同：6 / 3 / 3 |
| `large-1000.csv` | 边界：1000 条记录（每 10 条一个空姓名、每 25 条一个重复邮箱） | 总计 1000，合格 880，不合格 120 |

## 8. 完成情况

| 功能 | 状态 | 说明 |
| --- | --- | --- |
| 上传文件（选择/拖拽、处理中状态、可读错误提示） | 已完成 | 上传中禁用重复提交并显示「正在校验数据，请稍候…」；失败展示后端返回的中文原因 |
| 后端校验并按条返回结果 | 已完成 | 规则集中在 `RosterValidator`，前端无校验逻辑 |
| 展示统计与表格、三态筛选 | 已完成 | 总记录数/合格数/不合格数；表格含序号、清理后三列、校验结果、错误原因；筛选全部/合格/不合格 |
| 下载 `valid.csv` / `invalid.csv` | 已完成 | 均保留表头；下载由后端按历史 id 生成，可用于本次结果与历史记录 |
| 历史记录（倒序、详情、重新下载、重启后可用） | 已完成 | SQLite 持久化；列表项与详情页均可下载 |
| 异常场景（空文件、缺列、解析失败、非 UTF-8、只有表头） | 已完成 | 失败不写历史；只有表头可正常处理 |
| 自动化测试 | 已完成 | 67 个测试全部通过（单元 + 接口集成 + 真实 HTTP 错误契约 + 重启持久化） |
| 按测试报告修复缺陷（D-01～D-08） | 已完成 | D-01 非 .csv 拒绝与二进制提示；D-02 默认端口统一 8080 并重建 jar；D-03 恰好 10MB 可上传；D-04 405/415/406 与未知路径统一错误体；D-05 引号前后空白容错与行/字段定位；D-06 失败后旧结果标注「上一次成功结果」；D-07 全空白行规则写入 README；D-08 更新仓库推送状态与已验证范围 |
| README / AI_USAGE.md / Git 提交历史 | 已完成 | 见下文第 9 节 |

**实际耗时**：首轮约 30 分钟（2026-12-30 20:00–20:30，单个 AI 智能体完成）：环境排查（PATH 中只有 JRE、无 Maven）约 6 分钟，后端与测试约 10 分钟，前端约 6 分钟，构建/浏览器走查/重启验证约 6 分钟，文档与提交约 3 分钟；第二轮按测试报告修复约 25 分钟（21:05–21:30）：后端 5 项与前端 1 项修改约 12 分钟，测试补充与全量回归约 5 分钟，构建/起服务/页面验证约 5 分钟，文档与提交约 3 分钟。

## 9. Git 仓库

- 仓库根目录：`D:\CatPaw\Projects\272ce1cfd9f15d75d4d6f7d86e162d5a\CVS平台`，分支 `main`，保留分步提交历史（初始化 → 后端骨架与校验核心 → 单元测试 → 接口 → 集成测试 → 前端 → 文档 → 注释与日志 → 按测试报告修复缺陷）。
- 远端 `origin` 已配置为 `git@github.com:niuniu10351/CSV.git`（私有仓库，验收前需先为评审账号开通访问权限）。截至测试报告对应的提交 `493dd72`，本地 `main` 与 `origin/main` 一致（已推送）。
- 按测试报告修复缺陷的提交（`修复测试报告中的缺陷 D-01～D-08`）已提交到本地 `main`；当前环境没有可用的 SSH/HTTPS 凭据，**尚未推送到 origin**，请在具备仓库权限的环境中执行 `git push origin main`。
- 仓库中不含任何密钥或 `.tools/`、`data/` 等本地文件；根目录的 `人员名单CSV校验系统_*.docx`、`*.xlsx` 为需求方提供的 PRD / 测试用例大纲 / 测试报告 / 执行明细。

## 10. 已知问题与限制

1. **宽屏布局未目视验证**：妙手内置预览面板视口较窄（约 400px），走查截图均为窄屏单栏布局；浏览器自动化工具的 `viewport` 动作在本环境报 `Socket closed by daemon`（QA 报告同样记录到该环境限制），因此 ≥960px 的双栏布局（左结果 + 右侧历史）只做了代码与构建层面的确认，未截图验证。
2. **浏览器「另存为」落盘**：QA 测试报告已实测点击下载后系统下载目录生成 `valid.csv`（129 字节）与 `invalid.csv`（203 字节），文件名与内容正确；本机开发自查时自动化工具的 `download` 动作在含中文的工作区路径下报 `Downloaded file not found at expected path`，因此当时的自查改用页面内 `fetch` 校验响应头与逐字节正文（结果一致）。
3. **表格未分页 / 未做虚拟滚动**：1000 条一次渲染实测可用；若未来数据量上万，需要加分页或虚拟列表（当前需求验收上限 1000 条）。
4. **不保存原始上传文件**：历史仅存解析后的明细，足以重建两类下载；若需下载原始文件需扩展表结构。
5. **仅支持 UTF-8**：GBK 等非 UTF-8 编码会按需求提示失败，不自动转码；含 NUL 字节的 UTF-16/二进制内容会走「不是有效的文本」提示。
6. **单机单用户**：无登录/权限/并发控制；SQLite 以 `busy_timeout=5000` 与外键约束运行，写入在单个事务中完成，不适合多实例部署。
7. **无删除历史功能**：需求未要求，未实现。
8. **邮箱格式按题目给定正则**：不追求 RFC 5322 的完整性（如 `a@@b.com` 判为不合格，`a.b@c.d.ef` 判为合格）。
