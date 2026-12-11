# 施工安排与进度计划 (`IMPLEMENTATION_PLAN.md`)

---

## 1. 多模块工程结构与编码规范

### 1.1 Gradle 多模块布局

采用与 `JustItemsViewer` / `ET-UI-Lib` 一致的 `MC 26.1.2 + NeoForge ModDevGradle + Java 25` 多子项目结构，共享仓库、独立产物：

```text
et-quest/
├── settings.gradle.kts             # 引入 :et-quest 与 :et-quest-editor
├── build.gradle.kts                # 公共 Java 25 / Eaker Maven / 测试配置
├── gradle.properties               # 版本基线 (minecraftVersion=26.1.2, neoVersion=26.1.2.114+, java=25)
├── docs/                           # 架构、数据模型与施工文档
├── et-quest/                       # 【子模块 1】运行时模组 (Mod ID: et_quest)
│   └── src/main/java/xyz/eaker/etquest/
│       ├── ETQuestMod.java         # 模组入口、注册表与事件总线
│       ├── api/                    # 对外公共 API（自定义 Task/Reward、热重载钩子、事件）
│       ├── model/                  # 不可变 Record 数据模型与 Codec (QuestPack, Chapter, Quest, ...)
│       ├── task/                   # TaskType 注册表与内置 Task 实现
│       ├── reward/                 # RewardType 注册表与内置 Reward 实现
│       ├── progress/               # QuestProgressSavedData、倒排索引、事件监听器、Party 组队
│       ├── network/                # NeoForge CustomPayload 增量同步与 C2S 动作处理
│       ├── client/
│       │   ├── ui/                 # QuestScreen (ETScreen)、QuestCanvasElement、LeftChapterPanel、RightDetailDrawer
│       │   ├── toast/              # 原版风格任务完成 Toast
│       │   └── keybind/            # 打开任务书快捷键与游戏内 HUD 追踪器
│       └── compat/jiv/             # 可选软依赖：@JivPlugin、QuestRecipeCategory、书签组联动、剧透保护
├── et-quest-editor/                # 【子模块 2】开发期编辑器模组 (Mod ID: et_quest_editor)
│   ├── src/main/java/xyz/eaker/etquesteditor/
│   │   ├── ETQuestEditorMod.java   # 模组入口与 /etquest editor 指令
│   │   ├── server/                 # 内嵌 HTTP + WS 服务、Session Token 鉴权中间件
│   │   ├── bridge/                 # MainThreadBridge、注册表/JIV 配方查询、物品图标离屏渲染缓存
│   │   ├── api/                    # REST 路由控制器 (/api/pack, /api/chapters, /api/batch, /api/validate, ...)
│   │   └── layout/                 # DAG 拓扑自动排版算法 (Sugiyama / Layered Layout)
│   └── src/main/resources/web/     # Web 前端构建静态产物 (构建期自动同步)
└── web-editor/                     # 【前端工程】React 19 + TypeScript + React Flow + Vite
    ├── package.json
    └── src/
```

### 1.2 核心编码与设计规范

1. **包名与坐标规范**：
   - Maven Group：`io.github.eakerzt`
   - 产物命名：`et-quest-26.1.2-neoforge`、`et-quest-editor-26.1.2-neoforge`
   - Java 包根：`xyz.eaker.etquest` / `xyz.eaker.etquesteditor`（与 `xyz.eaker.etlib` 保持 Endless Tech 体系一致）。
2. **数据不可变性与快照切换**：
   - `QuestPack`、`Chapter`、`Quest` 全部使用 Java 25 `record` 建模；热重载时原子替换整个 `QuestPackSnapshot` 引用，避免多线程并发读取半加载状态。
3. **软依赖隔离**：
   - `compat/jiv/` 下所有引用 `eakerzt.jiv.*` 的类**严禁**被主包直接静态导入，必须通过 `ModList.get().isLoaded("jiv")` 保护的工厂类延迟加载，确保未装 JIV 时客户端/服务端零 `ClassNotFoundException`。
4. **单元测试优先**：
   - 纯数据层（JSON Codec 往返序列化、DAG 循环依赖检测、任务解锁状态机、自动排版算法）不依赖 MC 客户端启动，必须配备 JUnit 单元测试并在每次里程碑合并前通过 `./gradlew test`。

---

## 2. 分阶段施工安排与依赖关系

```mermaid
flowchart TD
    M0["M0: 多模块工程骨架与基线验证"] --> M1["M1: 核心数据模型、Codec 与进度引擎"]
    M1 --> M2["M2: etlib 原版风三栏 UI 与完整游玩闭环"]
    M1 --> M4["M4: et-quest-editor 后端 REST/WS 与 Agent API"]
    M2 --> M3["M3: JIV 双向深度联动 (含上游书签组 API)"]
    M3 -.->|配方查询/刷新联动| M4
    M4 --> M5["M5: Web 节点画布前端、热重载闭环与发布打磨"]
```

> **并行优化点**：完成 `M1`（数据模型与核心引擎）后，`M2/M3`（游戏内 UI 与 JIV 联动）与 `M4`（编辑器后端 API）可完全解耦并行推进。

---

## 3. 详细进度计划（里程碑 M0 – M5）

### 阶段 M0：工程骨架与依赖基线（预计 1–2 天）

| 工作包 | 内容 | 验收标准 |
| --- | --- | --- |
| **W0.1** | 初始化 Gradle 多模块工程（`:et-quest`、`:et-quest-editor`），配置 Java 25、NeoForge `26.1.2.114+`、Eaker Maven 与 `etlib` / `jiv` 依赖 | `./gradlew build` 通过，`runClient` / `runServer` 正常进入游戏，模组列表正确显示两个 Mod |
| **W0.2** | 配置测试框架（JUnit）与示例任务包资源目录（`config/et_quest/quests/` 自动释放一份最小演示包） | `./gradlew test` 绿灯 |

---

### 阶段 M1：核心数据模型、进度引擎与网络同步（预计 4–6 天）

| 工作包 | 内容 | 验收标准 |
| --- | --- | --- |
| **W1.1** | 实现 `QuestPack`、`ChapterGroup`、`RewardTable`、`Chapter`、`Quest`、`QuestLink`、`ChapterImage` Record 与完整 JSON `Codec` + `TextRef` 国际化 | 覆盖 `DATA_MODEL.md` 全部核心字段；单元测试验证 JSON 读写往返无损 |
| **W1.2** | 注册 `et_quest:task_type` 与 `et_quest:reward_type` 自定义注册表，落地 P0 类型（`item` / `fluid` / `checkmark` Task；`item` / `xp` / `choice` Reward） | 支持多态反序列化与未知类型安全报错 |
| **W1.3** | 实现 `QuestGraphValidator`（循环依赖检测、悬空引用检测、ID 唯一性校验）与磁盘加载/热重载管理器 | 非法配置在日志中清晰输出行/节点级定位信息，不崩溃 |
| **W1.4** | 基于 `ETManagedSavedData` 实现 `QuestProgressSavedData`、轻量 Party 组队指令、倒排索引事件监听（背包变化/提交/领取/可重复重置） | 单人与局域网多人实测进度持久化与重进存档不丢数据 |
| **W1.5** | 实现 6 个 NeoForge `CustomPayload`（全量任务包同步、全量进度同步、增量进度更新、提交任务、领取奖励、置顶追踪） | 多人联机下队友完成任务实时增量同步至全队客户端 |

---

### 阶段 M2：原版风三栏 UI 与游玩闭环（预计 5–7 天）

| 工作包 | 内容 | 验收标准 |
| --- | --- | --- |
| **W2.1** | 实现自定义 `QuestCanvasElement`：拖拽平移、滚轮缩放、节点形状渲染、5 种状态视觉区分、依赖连线与悬停/选中路径高亮、`QuestLink` 跳转 | 百节点章节下帧率稳定流畅，连线与状态清晰无错位 |
| **W2.2** | 基于 `etlib` DSL 实现左侧可折叠章节栏 + `ETSearch` 实时搜索（章节/任务/需求物品检索并居中定位） | 支持折叠展开与关键词搜索直达目标节点 |
| **W2.3** | 基于 `etlib` DSL 实现右侧滑出式详情面板（Drawer）+ 镜头自动避让 + 任务槽/流体槽渲染 + 提交与奖励领取（含多选一弹窗/内联选择器） | 点击节点平滑展开右侧详情、不遮挡选中节点；`Esc` 分级收起 |
| **W2.4** | 实现原版风格任务完成 Toast 提示、打开任务书快捷键、以及任务书内「一键领取全部奖励」与 HUD 置顶任务追踪 | 完整走通「接取 → 收集/提交 → Toast 提示 → 领奖」原版风闭环 |
| **W2.5** | 补齐 P1 Task/Reward 类型（`advancement`、`kill`、`dimension`、`biome`、`random`、`loot`、`command`） | P1 类型全部可触发、可领奖且有对应 UI 展示 |

---

### 阶段 M3：JIV 双向深度联动（预计 3–4 天）

| 工作包 | 内容 | 验收标准 |
| --- | --- | --- |
| **W3.1** | **[跨仓前置]** 在 `JustItemsViewer` 中为 `IBookmarkManager` 补充书签子组公开 API（支持命名子组、条目数量与 Tag 候选列表），并发布本地/快照版本 | JIV API 可被下游模组无反射调用 |
| **W3.2** | 在 `et-quest` 中实现 `@JivPlugin` 与槽位 `IResourceHoverable` 对接：任务槽/流体槽支持 `R`/`U`/`A`、屏幕避让矩形上报、右侧面板「收藏到书签组」按钮 | 悬停任务槽按 `R`/`U`/`A` 正常响应；点击收藏后 JIV 自动生成 `[任务] xxx` 书签组并可接入合成树 |
| **W3.3** | 注册 `et_quest:quest` JIV 配方分类（Input/Output 映射、不消耗 `∞` 标记、奖励池概率标记、任务状态徽章、卡片「在任务书中查看」反向跳转、剧透保护与热重载刷新） | 在 JIV 中查任意物品的 `R`/`U` 能看到关联任务卡片，点击跳转按钮精准定位到任务书节点 |

---

### 阶段 M4：`et-quest-editor` 后端服务与 AI Agent API（预计 4–5 天）

| 工作包 | 内容 | 验收标准 |
| --- | --- | --- |
| **W4.1** | 搭建内嵌 HTTP + WebSocket 服务（仅绑定 `127.0.0.1`）、随机 Session Token 鉴权、Origin 校验与 `/etquest editor` 指令 | 无 Token 请求返回 `401`；专用服默认不启动 |
| **W4.2** | 实现 `MainThreadBridge` 与实时注册表查询 API（items / fluids / tags / entities / biomes / advancements + JIV recipes 查询） | 外部脚本/Agent 可零幻觉查询当前整合包真实注册表 |
| **W4.3** | 实现物品/流体图标接口（资源包直出 + 3D 方块客户端离屏渲染 PNG 与本地缓存） | 浏览器直接 `<img>` 加载任意原版/模组方块与物品图标 |
| **W4.4** | 实现任务包/章节 CRUD、`POST /api/batch` 原子批量编排、`POST /api/validate` 全量校验、`POST /api/chapters/{id}/auto-layout` 拓扑自动排版与 `POST /api/reload` 热重载 | 使用 `curl` 或 AI Agent 脚本可通过纯 API 生成一整章任务并秒级热重载到游戏中 |

---

### 阶段 M5：Web 节点画布前端与收尾打磨（预计 5–7 天）

| 工作包 | 内容 | 验收标准 |
| --- | --- | --- |
| **W5.1** | 搭建 `web-editor`（React + TypeScript + React Flow），实现章节管理、无限画布拖拽/连线、节点网格吸附与 Undo/Redo | 流畅编排百节点章节，体验对标现代流程图工具 |
| **W5.2** | 实现右侧 Inspector 属性表单、实时物品/流体/Tag 选择器（带真实游戏图标）、一键自动排版、校验错误高亮与保存热重载 | 网页修改点击保存后，双屏游戏内任务书秒级刷新 |
| **W5.3** | 实现 WebSocket 实时联动（如游戏内快捷发送手持物品到编辑器当前槽位）与 Gradle 自动打包前端静态资源至 `et-quest-editor` JAR | 构建单命令产出可分发的 `et-quest` 与 `et-quest-editor` 两个 JAR |
| **W5.4** | 补齐 P2 Task/Reward 类型、编写 `llms.txt`（供 AI Agent 对接编辑器 API 的单页速查手册）与完整中英文 README | 文档与实测全部验收通过，准备首个 Alpha 发布 |

---

## 4. 关键风险与应对策略

| 风险项 | 影响范围 | 应对策略 |
| --- | --- | --- |
| **JIV `IBookmarkManager` 缺少子组 API** | M3「收藏到书签组」功能 | 已定位具体缺口；在 M3 开始前同步更新 `JustItemsViewer` 暴露子组 API，同时 `et-quest` 内做接口适配与降级兜底 |
| **MC 26.1.2 渲染/离屏 Framebuffer API 细节差异** | M4 3D 方块物品图标导出 | 优先直读资源包 2D 贴图覆盖 80% 物品；3D 模型图标采用懒加载 + 磁盘缓存，并在主线程渲染帧末尾安全执行 |
| **本地 Web 服务安全风险（恶意网页注入 `CommandReward`）** | M4 编辑器安全性 | 强制 `127.0.0.1` + 每次启动随机 Session Token + `Origin`/`Host` 白名单校验 + 专用服默认禁用 |
| **大型整合包任务数量庞大（1000+ 节点）** | M1 进度检测性能 / M2 画布帧率 | 服务端使用物品/实体倒排索引 + 增量同步；客户端画布实现视口裁剪（Frustum Culling），仅渲染可视区域内的节点与连线 |
