# 简历面试通 · Spring AI 流式版

上传简历 → AI 结构化识别 → 预测技术面考点（题目 + 参考答案）→ 按场景生成初面 / 群面 / 技术面 / 终面自我介绍。
**全链路 SSE 流式输出**：模型边生成，页面边出字，题库每题生成完立刻落库并推送卡片。

这是一个完整的全栈项目：Spring Boot 后端负责文件解析与模型调用，Vue 3 前端负责交互与流式渲染，MySQL 持久化简历、题目与自我介绍历史。

## 功能亮点

- **多格式简历解析**：PDF / DOCX / TXT / 图片截图，全部在后端用 PDFBox / POI 解析，不依赖浏览器插件。
- **图片型 PDF 自动视觉 OCR**：扫描件或“打印成图片”的 PDF 没有文字层，后端自动把每页渲染成 200 DPI 图片交给 `glm-4.5v` 逐字转录，文字实时回填输入框，改完错字再分析。
- **技术面题库逐题流式**：模型按“一行一题 JSON”输出，后端增量解析，解析出一道就入库并推给前端，不是等全部生成完才显示。
- **四场景自我介绍**：初面 / 群面 / 技术面 / 终面 × 风格 × 时长 × 重点，口语化文案可直接背诵，支持复制与历史版本。
- **AI 失败不丢原文**：识别前先落库原文，模型出错也能保留简历，重试不用重新上传。

## 技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Spring Boot 4.1.1 · Java 17 · Spring AI 2.0.1 |
| 模型 | 智谱 GLM（OpenAI 兼容端点 `https://open.bigmodel.cn/api/paas/v4`），文本 `glm-4.6` · 视觉 `glm-4.5v` |
| 数据库 | MySQL 8（`127.0.0.1:3308`，库 `interview_desk`，JPA 自动建表） |
| 文件解析 | Apache PDFBox 3（PDF，含渲染成图）· Apache POI（DOCX，含表格文本） |
| 前端 | Vue 3 · Vite · Element Plus |
| 传输 | POST + `text/event-stream`，前端用 fetch + ReadableStream 消费 |

## 目录结构

```
.
├── server/                      # Spring Boot 后端
│   └── src/main/java/com/yush/interviewdesk/
│       ├── controller/          # Resume / Question / Intro / Ping
│       ├── service/             # AiService / FileTextExtractor / PdfPageRenderer / OcrService / 三个业务服务
│       ├── entity/ repo/ dto/   # 数据模型与出入参
│       └── config/              # CORS、全局异常
│   └── src/test/                # 中文样例简历生成器
├── web/                         # Vue 3 前端
│   └── src/components/          # ResumePanel / QuestionPanel / IntroPanel
└── start-all.bat                # Windows 一键启动前后端
```

## 快速开始

前置：JDK 17、Maven、Node 18+、MySQL 8（本机 3308 端口，库 `interview_desk`）。

```bash
# 1. 配置模型 Key（不要写进代码）
export AI_API_KEY="你的智谱 API Key"

# 2. 启动后端 → http://localhost:8080
cd server && mvn spring-boot:run

# 3. 启动前端 → http://localhost:5173
cd web && npm install && npm run dev
```

Windows 下可直接双击 `start-all.bat`（两个窗口分别跑后端和前端）。

模型配置在 `server/src/main/resources/application.yml`，关键项：

```yaml
spring:
  ai:
    openai:
      api-key: ${AI_API_KEY}
      base-url: https://open.bigmodel.cn/api/paas/v4
      chat:
        timeout: 300s
        model: ${INTERVIEW_MODEL:glm-4.6}
app:
  vision:
    model: ${AI_VISION_MODEL:glm-4.5v}
    dpi: 200
    max-pages: 5
    max-tokens: 8192
```

## 接口一览

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/ping` | 健康检查，返回当前模型 |
| GET | `/api/ping/llm?q=` | 最小流式探针，排查模型链路 |
| POST | `/api/resumes/extract` | 上传文件抽文本（multipart，不调模型）；图片型 PDF 返回 `needOcr:true` |
| POST | `/api/resumes/ocr` | 图片型 PDF / 截图 → 视觉 OCR 流式转录（multipart + SSE） |
| POST | `/api/resumes/analyze` | 流式识别简历并落库 |
| GET / DELETE | `/api/resumes`、`/api/resumes/{id}` | 简历库（删除级联删题目与自我介绍） |
| POST | `/api/questions/generate` | 流式生成题库，逐题推送 |
| GET | `/api/questions?resumeId=` | 题目列表 |
| PATCH | `/api/questions/{id}/mastered` | 标记已掌握 |
| POST | `/api/intros/generate` | 流式生成自我介绍 |
| GET | `/api/intros?resumeId=` | 历史版本 |

SSE 事件协议：

| 事件 | 时机 | data |
| --- | --- | --- |
| `meta` | 开始时 | 简历：`{resumeId,title}`；题库：`{resumeId,count,focus}` |
| `page` | OCR 逐页 | `{index,total}` |
| `token` | 每个 token | `{text}` |
| `item` | 每解析出一道题 | 题目对象（逐题落库、逐题推送） |
| `done` | 结束 | 简历：`{parsed,title}`；题库：`{count}`；自我介绍：完整记录 |
| `error` | 出错 | `{message}`（已翻译成中文原因） |

## 图片型 PDF 视觉 OCR 的四个关键参数

这些参数是实测踩坑后的默认值，改之前请先看说明：

| 配置 | 默认 | 说明 |
| --- | --- | --- |
| `app.vision.model` | `glm-4.5v` | 别为了快换成 `glm-4.6v`：实测它把“顾”认成“张”，姓名会错 |
| `app.vision.disable-thinking` | `true` | GLM 思考模式多吃 50 秒和大量输出 token；关掉后单页 90s → 43s |
| `app.vision.max-tokens` | `8192` | 开思考时 4096 会在简历中段截断，项目经历整段丢失 |
| `spring.ai.openai.chat.timeout` | `300s` | 默认 60s 会把长流拦腰截断并报 `Stream failed` |

## 样例文件

```bash
mvn test -Dtest=SampleFileGeneratorTest
```

会在 `server/target/samples/` 生成两份中文样例简历（PDF / DOCX），可直接拖进页面试用。

## 常见问题

| 现象 | 原因 / 处理 |
| --- | --- |
| 图片型 PDF 上传后没反应 | 看“视觉识别”状态条；单页约 30-45 秒，多页按页累加 |
| 识别出的姓名有错字 | 换 `app.vision.model=glm-4v-plus`，或直接在文本框里改 |
| 上传 `.doc` 报错 | 老二进制格式，Word 里另存为 `.docx` |
| 顶部显示“后端未连接” | 后端没起，或不是 8080 端口 |
| “模型鉴权失败” | 环境变量 `AI_API_KEY` 无效/过期，换 Key 后重启后端 |

## 说明

- 模型 API Key 只走环境变量，仓库里不含任何密钥。
- 本项目用于求职面试准备，AI 生成的题目与答案请结合自己的真实经历核对后再使用。
