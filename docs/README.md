# ET Quest (`et-quest`) 架构与设计文档

> 面向 **Minecraft 26.1.2 / NeoForge / Java 25** 的新一代原版风格任务模组与外部 Web/Agent 编排编辑器。

---

## 文档导航

| 文档 | 内容说明 |
| --- | --- |
| [ARCHITECTURE.md](./ARCHITECTURE.md) | 系统总架构、双模组职责划分、原版风三栏 UI 设计规范、JIV 深度联动规范、`et-quest-editor` 内嵌 Web/Agent API 与安全规范 |
| [DATA_MODEL.md](./DATA_MODEL.md) | 对齐 FTB Quests 的现代化核心数据模型（JSON + Codec）、目录布局、Task/Reward 多态注册表、玩家/团队进度存储与网络增量同步协议 |
| [IMPLEMENTATION_PLAN.md](./IMPLEMENTATION_PLAN.md) | 多模块 Gradle 工程结构、开发规范、分阶段施工安排（M0–M5）、工作包依赖、验收标准与前置风险项 |

---

## 项目核心定位与差异化

现有任务模组（FTB Quests / Better Questing）在 26.1.2 NeoForge 及 Endless Tech 生态中存在三大痛点：界面风格脱离原版 MC、详情交互依赖弹窗或整页跳转、以及与自研物品查看器 **JIV (Just Items Viewer)** 无法原生联动。

`et-quest` 的核心设计目标：

1. **原版 MC 风格 + Master-Detail 三栏布局**：
   - **左栏（可折叠）**：章节列表与搜索框（复用 `etlib` 的 `ETSearch`）。
   - **中栏（主画布）**：可平移/缩放的任务树画布，支持依赖路径高亮与镜头自动避让。
   - **右栏（滑出式详情面板）**：点击节点右侧平滑展开任务详情、提交按钮与奖励领取，告别多层弹窗与整页跳转。
   - 视觉基于 `etlib` 声明式 DSL 与 `UITheme.VANILLA`，无缝兼容原版风资源包与 `F3+T` 主题热重载。
2. **与 JIV 的一等公民双向联动**：
   - 任务槽/流体槽原生支持 `R`（查配方）、`U`（查用途）、`A`（收藏），并提供「一键收藏到书签组」将整个任务的需求导入 JIV 书签组/合成树。
   - 类似 GTNH，将任务注册为 JIV 专属配方分类（`Quest` Category），支持查询物品可提交哪些任务或可从哪些任务获得，并支持点击卡片反向跳转定位至任务书节点。
3. **运行时与编辑器双模组解耦（Web + AI Agent 友好）**：
   - `et-quest`：轻量级纯运行时模组，玩家端零编辑器负担。
   - `et-quest-editor`：开发期独立模组，内嵌本地 HTTP + WebSocket 服务与现代 Web 节点画布前端，同时暴露面向 **AI Agent 自动化编排**的 REST API，直接访问实时游戏注册表、JIV 配方与热重载能力。

---

## 技术栈基线

| 维度 | 基线版本 / 选型 | 说明 |
| --- | --- | --- |
| Minecraft | `26.1.2` | 现代 Data Components、`ValueOutput`/`ValueInput`、`Identifier` |
| Mod Loader | NeoForge `26.1.2.114+` | 对齐 `etlib` 与 `jiv` 运行环境 |
| Java | Java `25` | 启用现代 Record / Sealed Interface / Pattern Matching |
| Maven 组与仓库 | `io.github.eakerzt` / `https://maven.eaker.xyz/releases` | 自建 Eaker Maven 与本地联调 |
| 基础库依赖 | `etlib` (`xyz.eaker.etlib`) `0.3+` | 声明式 UI、主题、`ETClientOverlayManager`、`ETSearch`、`ETManagedSavedData` |
| 物品查看器联动 | `jiv` (`eakerzt.jiv`) `0.0.5+` | 可选软依赖（Soft Dependency），通过 `@JivPlugin` 集成 |
| Web 编辑器前端 | TypeScript + React + React Flow + Vite | 构建静态产物打入 `et-quest-editor` JAR |
| 编辑器内嵌服务 | Javalin / Netty（或 JDK `HttpServer` + 轻量 WS） | 仅绑定 `127.0.0.1`，带随机 Session Token 鉴权 |
