# 系统架构与设计规范 (`ARCHITECTURE.md`)

---

## 1. 双模组解耦架构

项目采用 **运行时模组 (`et-quest`)** 与 **编辑器模组 (`et-quest-editor`)** 物理拆分策略，同仓多模块管理、独立发布 JAR。

```mermaid
flowchart LR
    subgraph Runtime["et-quest (玩家端 / 服务端运行时)"]
        Core["数据模型 & Codec (JSON)"]
        Engine["进度引擎 & 事件监听"]
        Net["增量网络同步 (NeoForge Payload)"]
        UI["原版风三栏 UI (etlib DSL)"]
        JivPlugin["JIV 双向联动插件 (@JivPlugin)"]
        Core --> Engine
        Engine --> Net
        Engine --> UI
        Core --> JivPlugin
        UI <--> JivPlugin
    end

    subgraph Editor["et-quest-editor (仅开发/整合包制作期加载)"]
        Http["内嵌 HTTP + WS 服务 (127.0.0.1)"]
        Bridge["主线程桥接器 & 注册表/图标查询"]
        WebUI["Web 节点画布前端 (React Flow)"]
        Agent["外部 AI Agent / 自动化脚本"]
        WebUI <-->|HTTP / WS + Token| Http
        Agent <-->|REST API + Token| Http
        Http <--> Bridge
    end

    Bridge -->|读取注册表 / 写盘 / 触发热重载| Core
    Bridge -.->|查询配方与图标| JivPlugin
```

### 1.1 模块职责边界

| 模块 | Mod ID | 依赖关系 | 核心职责 | 发行场景 |
| --- | --- | --- | --- | --- |
| `et-quest` | `et_quest` | 必选 `etlib`；可选 `jiv` | 任务数据加载与校验、玩家/团队进度追踪、网络同步、原版风三栏 UI、Toast 通知、JIV 双向联动、热重载钩子 | 正式整合包（客户端 + 服务端） |
| `et-quest-editor` | `et_quest_editor` | 必选 `et_quest`；可选 `jiv` | 本地 HTTP/WS 服务、托管 Web 编辑器静态资源、暴露 MC 注册表/Tag/JIV 配方/物品图标接口、提供批量编排与自动排版 API、实时热重载通知 | 仅开发期 / 整合包作者本地 |

> **关键约束**：`et-quest` 严禁反向依赖 `et-quest-editor`。运行时只需对外提供干净的内部服务接口（`QuestManager#reloadFromDisk()`、`QuestPackSnapshot`、`QuestGraphValidator` 等）供 `et-quest-editor` 调用。

---

## 2. 原版风三栏 UI 设计规范（基于 `etlib`）

### 2.1 界面布局结构（Master-Detail）

任务书界面继承 `ETScreen`（无需服务端容器菜单，提交物品/领取奖励通过轻量 C2S Payload 交互，避免打开任务书中断玩家背包或产生容器同步负担）。

```text
┌──────────────┬───────────────────────────────────────┬──────────────────────────┐
│ [🔍 搜索...] │                                       │  [图标] 任务标题      [×] │
├──────────────┤                                       │  副标题 / 状态徽章         │
│ ▼ 章节组 A   │            任务树画布 Canvas           ├──────────────────────────┤
│   • 初入世界  │       [N1] ──▶ [N2] ──▶ [N3]          │  描述文本 (可滚动/分页)    │
│   • 蒸汽时代  │                  └────▶ [N4]          ├──────────────────────────┤
│ ▶ 章节组 B   │                                       │  需求 (Tasks)  [★书签组] │
│              │  [定位居中] [缩放 -/+] [筛选状态]       │  [物品槽] [流体槽] [勾选]  │
│              │                                       │         [一键提交]        │
│ [◀ 折叠]     │                                       ├──────────────────────────┤
│              │                                       │  奖励 (Rewards)           │
│              │                                       │  [物品奖励] [奖励池]       │
│              │                                       │         [领取奖励]        │
└──────────────┴───────────────────────────────────────┴──────────────────────────┘
   左侧章节栏                 中间自定义画布                 右侧滑出式详情面板
  (etlib DSL)             (QuestCanvasElement)                (etlib DSL)
```

### 2.2 交互与视觉细则

1. **原版视觉一致性**：
   - 面板底框、滚动条、按钮、物品槽位均使用 `etlib` 的 `UITheme.VANILLA` 及原版九宫格（Nine-Slice）规范，支持 `assets/<ns>/et_themes/` 覆写与 `F3+T` 热重载。
   - 任务完成通知采用原版风格右上角 Toast（复用 MC 原版 `Toast` 渲染管道，支持 `disable_toast` 字段关闭）。
2. **右侧详情面板（Drawer）**：
   - 默认收起；点击任意可见任务节点后从右侧平滑滑出（宽度约 `180px–220px`，按屏幕宽度自适应）。
   - 点击画布空白处或按 `Esc` 优先收起右侧面板；再次按 `Esc` 关闭任务书界面。
   - **镜头自动避让**：若被点击节点在右侧面板展开后会落入面板遮挡区（或距离右边缘过近），画布视角平滑插值左移，使选中节点保持在剩余可视画布的舒适区域内。
3. **画布体验 (`QuestCanvasElement`)**：
   - 继承 `etlib` 的 `UIElement`，内部维护相机状态 `(camX, camY, zoom)`，支持左键/中键拖拽平移、滚轮以鼠标为中心缩放。
   - **依赖路径高亮**：悬停或选中节点时，高亮其直接前置（上游）与后续解锁（下游）连线及节点，其余无关节点略微降暗。
   - **节点视觉状态**：清晰区分 `LOCKED`（未解锁/灰暗）、`AVAILABLE`（可进行/原版常规框）、`IN_PROGRESS`（进行中/带进度环或进度条）、`COMPLETED_UNCLAIMED`（已完成待领奖/金色高亮+角标）、`COMPLETED`（已领奖/绿色对勾）。
   - **跨章节跳转**：点击 `QuestLink` 节点时，提供一键跳转至原任务所在章节并居中定位的能力。
4. **搜索集成 (`ETSearch`)**：
   - 左侧栏顶部搜索框直接接入 `etlib` 的 `ETSearch`，支持按章节名、任务标题、副标题、任务需求/奖励物品名进行 1~3-gram 子串检索（兼容拼音插件），点击搜索结果直接切换章节并居中选中目标节点。

---

## 3. JIV 深度联动设计规范

`et-quest` 通过可选软依赖接入 `JustItemsViewer`（检测到 `ModList.get().isLoaded("jiv")` 时启用，未安装 JIV 时完全降级无报错）。插件入口类实现 `eakerzt.jiv.api.IModPlugin` 并标注 `@JivPlugin`。

### 3.1 联动点一：任务槽 `R`/`U`/`A` 与「一键收藏到书签组」

1. **槽位悬停协议与快捷键**：
   - 右侧详情面板中的 `ItemTask` / `FluidTask` / `ItemReward` / `LootReward` 槽位均实现 `etlib` 的 `IResourceHoverable` 接口（返回对应的 `ItemStack` / `FluidStack`，Tag 类型返回当前轮播项）。
   - 结合 `ETClientOverlayManager` 与 JIV 的 `IGuiHandlerRegistration`：
     - 悬停任务槽位按 JIV 绑定的 `R`（查配方）、`U`（查用途）、`A`（单个收藏）直接触发 JIV 原生行为。
     - 通过 `ETClientOverlayManager.hostOccupiedRects(Screen)` 正确上报三栏占用区域，避免 JIV 侧边栏与右侧任务详情面板重叠（任务书默认仅在需要时展示 JIV 书签栏或避让右侧详情面板）。
2. **「收藏到书签组」按钮**：
   - 右侧详情面板的「需求 (Tasks)」标题旁放置 **「收藏到书签组」** 按钮。
   - 点击后：
     - 收集该任务中**尚未完成**的物品/流体需求（默认按剩余数量；按住 `Shift` 点击则按任务原始全量）。
     - 在 JIV 中创建一个以 `[任务] <任务标题>` 命名的书签子组（Bookmark Subgroup），写入需求数量与 Tag 候选列表，方便玩家直接接入 JIV 的**合成树（Crafting Tree）**与自动合成规划。
   - **⚠️ 上游接口扩展需求（已确认）**：
     - 经核查 `JustItemsViewer` 当前源码，`eakerzt.jiv.api.runtime.IBookmarkManager` 目前仅暴露了单条目的 `contains / add / remove` 方法，尚未向外部模组暴露「创建命名书签子组并写入带数量/候选列表条目」的公共 API。
     - **施工策略**：在 `M3` 阶段前，先在 `JustItemsViewer` 侧补充 `IBookmarkManager` 的子组 API（或在 `et-quest` 中定义适配层，初期降级为逐个 `IBookmarkManager#add(...)`，待 JIV 升级后无缝切换为子组模式）。

### 3.2 联动点二：将任务注册为 JIV 专属配方分类（GTNH 风格）

在 JIV 中注册独立配方分类 `et_quest:quest`（图标为任务书图标，标题为「任务 / Quests」）：

| 配方槽位类型 | 映射来源 | JIV 视觉标注 |
| --- | --- | --- |
| **Input 槽** | `ItemTask`、`FluidTask` | `consume_items == false`（仅检测/持有任务）时标注 JIV 原生 **不消耗 `∞` 标记**；流体槽显示准确 mB 数值；Tag 任务支持槽位轮播 |
| **Output 槽** | `ItemReward`、`LootReward` / `RandomReward` / `ChoiceReward` | 奖励池物品标注 JIV 原生 **概率/权重标记（chance marker）**，并在 Tooltip 注明「多选一」或「随机抽取」 |

- **卡片头部与双向跳转**：
  - 配方卡片顶部渲染：`章节名 › 任务标题` 以及玩家当前进度状态徽章（未解锁 / 进行中 / 已完成）。
  - 卡片右上角提供 **「在任务书中查看」** 按钮：点击后直接打开 `et-quest` 界面，自动切换至对应章节并居中选中该任务节点。
- **剧透保护与热重载同步**：
  - 对 `invisible == true` 或 `hide_until_deps_complete == true` 且玩家尚未解锁的任务，通过 JIV 的 `IRecipeManager#hideRecipes(...)` 动态隐藏；玩家解锁该任务后实时调用 `unhideRecipes(...)` 显示（提供客户端/OP 配置项允许关闭剧透保护）。
  - 当 `et-quest-editor` 触发任务包热重载时，同步刷新 JIV 中的 `et_quest:quest` 配方列表。

---

## 4. `et-quest-editor` 内嵌 Web 与 Agent API 规范

### 4.1 架构与安全边界

1. **绑定地址**：内嵌 HTTP/WS 服务**严格默认仅绑定 `127.0.0.1`**，端口默认 `25880`（冲突时自动顺延，可在配置中修改）。
2. **Session Token 鉴权**：
   - 每次客户端启动编辑器服务时生成 32 字节加密随机 Token。
   - 玩家在游戏内执行 `/etquest editor` 时，聊天栏输出可点击的本地 URL：`http://127.0.0.1:25880/?token=<SESSION_TOKEN>`。
   - 所有 `/api/**` 与 `/ws` 写/读请求必须携带 `Authorization: Bearer <token>`（或初始化 WS 时的查询参数 Token），同时校验 `Origin` / `Host` 头，防止恶意网页通过 CSRF 注入 `CommandReward`。
3. **运行环境保护**：专用服务端（Dedicated Server）默认**完全关闭**编辑器服务，仅在本地客户端或显式开启开发配置时启动。
4. **线程安全模型**：
   - HTTP 处理线程严禁直接读写 MC `Level`、`RegistryAccess`、`QuestManager` 或触发 OpenGL 离屏渲染。
   - 所有涉及 MC 状态的操作统一通过 `MainThreadBridge` 派发至 `server.execute(...)` / `Minecraft.getInstance().execute(...)`，以 `CompletableFuture` 带超时（默认 5s）返回结果。

### 4.2 面向 Web 前端与 AI Agent 的 REST API 契约

所有接口统一返回 JSON，错误格式统一为 `{ "error": "ERROR_CODE", "message": "...", "details": [...] }`。

| 分组 | 方法与路径 | 说明 |
| --- | --- | --- |
| **元信息与 Schema** | `GET /api/meta/info` | 返回 MC/NeoForge/Mod 版本、当前加载的任务包路径、只读状态 |
| | `GET /api/meta/schema` | 返回任务包 JSON Schema 与所有已注册 Task/Reward 类型清单（供 Agent 零幻觉生成） |
| **实时注册表查询** | `GET /api/registry/items?q=&mod=&tag=&limit=50` | 模糊搜索当前整合包真实存在的物品 ID、本地化名称与所属 Mod |
| | `GET /api/registry/fluids?q=&limit=50` | 查询流体 ID 与名称 |
| | `GET /api/registry/tags?type=item\|fluid\|entity&q=` | 查询真实存在的 Tag 列表 |
| | `GET /api/registry/entities` / `biomes` / `advancements` | 查询实体、群系、原版进度 ID |
| | `GET /api/jiv/recipes?item=<id>` | （安装 JIV 时可用）查询某物品的合成路径，辅助 Agent 按科技树自动编排任务线 |
| **图标资源服务** | `GET /api/assets/icon/item/{ns}/{path}` | 返回物品图标 PNG（优先读取资源包贴图，3D 方块/模型按需客户端离屏渲染并磁盘缓存） |
| | `GET /api/assets/icon/fluid/{ns}/{path}` | 返回流体静态贴图 PNG |
| **任务包读写** | `GET /api/pack` | 获取全局配置、章节分组、奖励池与章节索引摘要 |
| | `PUT /api/pack` | 更新全局配置、章节分组或奖励池 |
| | `GET /api/chapters/{chapterId}` | 获取单个章节完整数据（含 `quests`、`quest_links`、`images`） |
| | `PUT /api/chapters/{chapterId}` | 创建或全量更新单个章节（写入前强制执行图校验） |
| | `DELETE /api/chapters/{chapterId}` | 删除章节 |
| **Agent 高阶编排** | `POST /api/batch` | **原子批量操作**：在一次请求中执行多个 `create/update/delete` 操作，任一校验失败则整体回滚 |
| | `POST /api/chapters/{chapterId}/auto-layout` | 按依赖拓扑（Layered DAG / Sugiyama 算法）自动计算节点 `(x, y)` 坐标 |
| | `POST /api/validate` | 校验整个任务包：检测循环依赖、悬空 `dependencies`、不存在的物品/流体/Tag/奖励池 ID |
| | `POST /api/reload` | 触发游戏内 `et-quest` 热重载并刷新 JIV 任务配方 |
| **实时双向同步** | `WS /ws` | 推送热重载结果、校验警告，以及游戏内快捷联动事件（如手持物品按快捷键直接发送到 Web 编辑器当前槽位） |

### 4.3 Web 前端架构选型

- 技术栈：`React 19 + TypeScript + Vite + React Flow + Zustand + Tailwind CSS`。
- 核心功能：无限画布节点拖拽与网格吸附、连线编辑前置依赖、右侧 Inspector 属性表单、物品/流体实时搜索选择器（带真实游戏图标）、一键拓扑自动排版、Undo/Redo 历史栈、校验错误面板与热重载状态指示灯。
- 构建集成：前端 `dist/` 打包输出至 `et-quest-editor/src/main/resources/web/`，由 Gradle 构建流程统一打入 JAR，开发者无需额外安装 Node.js 即可运行编辑器。
