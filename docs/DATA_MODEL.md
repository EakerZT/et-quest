# 核心数据结构与存储规范 (`DATA_MODEL.md`)

> 领域模型全面对齐 **FTB Quests** 多年沉淀的完整字段覆盖，并在底层执行 4 项现代化升级：**标准 JSON + MC `Codec`、语义化可读 ID、26.1.2 原生 Data Components、`Component` 原生国际化**。

---

## 1. 磁盘文件目录布局

默认加载路径为 `config/et_quest/quests/`（同时预留数据包 `data/<namespace>/et_quest/` 只读覆盖/合并能力，开发期编辑器直接读写 `config/et_quest/quests/`）。

```text
config/et_quest/quests/
├── pack.json                       # 全局任务包配置
├── chapter_groups.json             # 章节分组与排序
├── reward_tables/                  # 奖励池（每池独立文件，便于复用与 Git 协作）
│   ├── common_materials.json
│   └── tier1_lootbag.json
└── chapters/                       # 章节（每章节独立文件，支持单章热重载）
    ├── 01_getting_started.json
    └── 02_steam_age.json
```

### 1.1 ID 命名规范

- 弃用 FTB Quests 的 64-bit 随机 Hex ID，改用人类与 AI Agent 可读的语义化字符串 ID（正则：`^[a-z0-9_./-]+$`，推荐格式如 `getting_started/craft_crafting_table`）。
- 章节内 `Task` 与 `Reward` 的 `id` 只需在所属 `Quest` 内唯一（如 `task_1`、`get_planks`）；跨章节引用统一使用 `Quest` 的全局唯一 `id`。
- 未来制作 FTB Quests `.snbt` 导入器时，旧版 Hex ID 合法兼容，可原样保留或可选映射为可读 ID。

### 1.2 文本与国际化（`TextRef`）

所有展示文本字段（`title`、`subtitle`、`description` 行等）统一使用 `TextRef` Codec，兼容两种写法：
- **纯字符串**：`"合成工作台"` 直接按字面量渲染；若以 `@` 开头（如 `"@et_quest.ch1.q1.title"`）则自动解析为原版翻译键 `Component.translatable(...)`。
- **完整原版文本组件 JSON**：`{ "translate": "et_quest.ch1.q1.title", "color": "gold" }`，完全支持原版样式、颜色与点击事件。

---

## 2. 静态任务包 Schema 定义

### 2.1 全局配置 (`pack.json`)

```json
{
  "schema_version": 1,
  "title": "@et_quest.pack.title",
  "icon": { "item": "minecraft:book" },
  "default_quest_shape": "square",
  "default_quest_size": 1.0,
  "default_hide_dependency_lines": false,
  "progression_mode": "linear",
  "pause_game": false,
  "disable_gui": false,
  "lock_message": "",
  "grid_scale": 0.5,
  "team_mode": "party"
}
```

| 字段 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `schema_version` | `int` | `1` | Schema 主版本号，用于未来平滑迁移 |
| `default_quest_shape` | `enum` | `"square"` | 节点默认形状：`square` / `rsquare` / `circle` / `diamond` / `pentagon` / `hexagon` / `octagon` / `gear` / `heart` / `none` |
| `progression_mode` | `enum` | `"linear"` | `linear`（必须完成前置才开始计进度） / `flexible`（可提前触发进度，解锁后立即生效） |
| `team_mode` | `enum` | `"party"` | `individual`（纯个人） / `party`（内置轻量组队共享，见第 4 节） |

### 2.2 章节分组 (`chapter_groups.json`)

```json
{
  "groups": [
    { "id": "main_line", "title": "主线时代", "order_index": 0 },
    { "id": "side_quests", "title": "支线挑战", "order_index": 1 }
  ]
}
```

### 2.3 奖励池 (`reward_tables/<id>.json`)

```json
{
  "id": "common_materials",
  "title": "基础材料包",
  "icon": { "item": "minecraft:chest" },
  "empty_weight": 0.0,
  "loot_size": 1,
  "use_title": true,
  "rewards": [
    {
      "weight": 10.0,
      "reward": {
        "type": "et_quest:item",
        "item": { "id": "minecraft:iron_ingot", "count": 8 }
      }
    },
    {
      "weight": 5.0,
      "reward": {
        "type": "et_quest:item",
        "item": { "id": "minecraft:gold_ingot", "count": 4 }
      }
    }
  ]
}
```

### 2.4 章节文件 (`chapters/<id>.json`)

```json
{
  "id": "01_getting_started",
  "group": "main_line",
  "order_index": 0,
  "title": "初入世界",
  "subtitle": ["收集第一批基础资源"],
  "icon": { "item": "minecraft:oak_log" },
  "default_quest_shape": "rsquare",
  "default_hide_dependency_lines": false,
  "always_invisible": false,
  "consume_items": false,
  "auto_pin": false,
  "images": [
    {
      "x": -2.0,
      "y": -2.5,
      "width": 4.0,
      "height": 1.0,
      "rotation": 0.0,
      "image": "et_quest:textures/gui/banner_ch1.png",
      "hover": ["欢迎来到 Endless Tech"],
      "click": "",
      "dependency": ""
    }
  ],
  "quest_links": [
    {
      "id": "link_steam_boiler",
      "linked_quest": "02_steam_age/bronze_boiler",
      "x": 6.0,
      "y": 0.0,
      "shape": "hexagon",
      "size": 1.2
    }
  ],
  "quests": [
    {
      "id": "01_getting_started/first_wood",
      "x": 0.0,
      "y": 0.0,
      "size": 1.0,
      "shape": "rsquare",
      "icon": { "item": "minecraft:oak_log" },
      "icon_scale": 1.0,
      "title": "第一棵树",
      "subtitle": "致富先撸树",
      "description": [
        "砍伐任意原木，开启你的工业之旅。",
        "提示：悬停下方任务槽按 R/U 可直接调用 JIV 查配方。"
      ],
      "dependencies": [],
      "dependency_requirement": "all_completed",
      "min_required_dependencies": 0,
      "min_required_tasks": 0,
      "hide_until_deps_complete": false,
      "hide_until_deps_visible": false,
      "hide_dependency_lines": false,
      "invisible": false,
      "invisible_until_tasks": 0,
      "optional": false,
      "can_repeat": false,
      "progression_mode": "default",
      "disable_toast": false,
      "hide_text_until_complete": false,
      "tasks": [
        {
          "id": "get_logs",
          "type": "et_quest:item",
          "title": "收集任意原木",
          "ingredient": { "tag": "minecraft:logs" },
          "count": 16,
          "consume_items": false,
          "only_from_crafting": false,
          "match_components": "fuzzy",
          "optional_task": false
        }
      ],
      "rewards": [
        {
          "id": "reward_axe",
          "type": "et_quest:item",
          "item": { "id": "minecraft:stone_axe", "count": 1 },
          "team_reward": false,
          "auto_claim": "default"
        },
        {
          "id": "reward_xp",
          "type": "et_quest:xp",
          "xp": 50,
          "team_reward": false
        }
      ]
    }
  ]
}
```

### 2.5 Quest 核心控制字段说明

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `dependencies` | `List<String>` | 前置任务 ID 列表（允许跨章节引用） |
| `dependency_requirement` | `enum` | `all_completed` / `one_completed` / `all_started` / `one_started` |
| `min_required_dependencies` | `int` | `> 0` 时覆盖上述策略，要求至少完成 N 个前置 |
| `min_required_tasks` | `int` | `> 0` 时只需完成其中 N 个非可选 Task 即视为完成 |
| `hide_until_deps_complete` | `boolean` | 前置完成前隐藏该节点（同时联动 JIV 剧透保护） |
| `hide_until_deps_visible` | `boolean` | 任一前置不可见时隐藏该节点 |
| `invisible` / `invisible_until_tasks` | `boolean` / `int` | 隐藏任务；完成指定数量 Task 前对玩家完全不可见 |
| `optional` | `boolean` | 可选支线任务，不阻塞主线章节完成度统计 |
| `can_repeat` | `boolean` | 领取全部奖励后是否自动重置进度允许重复完成 |
| `progression_mode` | `enum` | `default`（继承全局） / `linear` / `flexible` |

---

## 3. Task 与 Reward 多态注册表

使用 NeoForge 自定义 `Registry`（`et_quest:task_type` 与 `et_quest:reward_type`）驱动 `Codec` 多态分发，第三方模组可零侵入扩展自定义类型。

### 3.1 内置 Task 类型

| Type ID | 优先级 | 核心字段 | 说明 |
| --- | --- | --- | --- |
| `et_quest:item` | **P0** | `ingredient` (物品/Tag/DataComponentPredicate), `count` (`long`), `consume_items`, `only_from_crafting`, `match_components` (`strict`/`fuzzy`/`ignore`) | 核心物品检测/提交任务，原生对接 JIV |
| `et_quest:fluid` | **P0** | `fluid` / `fluid_tag`, `amount` (`long`, mB), `consume_fluid` | 流体提交任务（支持手持容器一键提交） |
| `et_quest:checkmark` | **P0** | `title` | 勾选确认任务（教程/阅读说明类） |
| `et_quest:advancement` | **P1** | `advancement` (`Identifier`), `criterion` (可选) | 原版/模组进度联动 |
| `et_quest:kill` | **P1** | `entity` / `entity_tag`, `value` (`long`) | 击杀指定实体计数 |
| `et_quest:dimension` | **P1** | `dimension` (`Identifier`) | 抵达指定维度 |
| `et_quest:biome` | **P1** | `biome` / `biome_tag` | 探索指定生物群系 |
| `et_quest:structure` | **P2** | `structure` / `structure_tag` | 发现指定结构 |
| `et_quest:stat` | **P2** | `stat` (`Identifier`), `value` (`long`) | 原版统计数据（如步行距离、挖掘数） |
| `et_quest:xp` | **P2** | `value` (`long`), `points` (`boolean`, 经验点或等级) | 经验值消耗/检测 |
| `et_quest:custom` | **P2** | `max_progress` (`long`), `icon` | 脚本/指令外部推进的自定义任务 |

### 3.2 内置 Reward 类型

| Type ID | 优先级 | 核心字段 | 说明 |
| --- | --- | --- | --- |
| `et_quest:item` | **P0** | `item` (`ItemStack`), `count` (`int`), `random_bonus` (`int`) | 固定物品奖励（含可选随机额外数量） |
| `et_quest:xp` | **P0** | `xp` (`int`) / `xp_levels` (`int`) | 经验点或经验等级奖励 |
| `et_quest:choice` | **P0** | `table_id` (`String`) | 多选一奖励（引用 `RewardTable`） |
| `et_quest:random` | **P1** | `table_id` (`String`) | 随机抽取奖励（引用 `RewardTable`） |
| `et_quest:loot` | **P1** | `table_id` (`String`) | 战利品表抽取（可与原版 `LootTable` 对接） |
| `et_quest:command` | **P1** | `command` (`String`), `elevate_perms`, `silent` | 执行服务端指令（支持 `@p` 等占位符） |
| `et_quest:toast` | **P2** | `title`, `description`, `icon` | 纯通知/解锁提示奖励 |

> 所有 Reward 共享公共字段：`id`、`team_reward`（`true` 全队仅领一次，`false` 每人独立领取）、`auto_claim`（`default` / `disabled` / `enabled` / `no_toast`）、`exclude_from_claim_all`（是否排除出「一键领取全部奖励」）。

---

## 4. 运行时进度模型与网络同步协议

### 4.1 持久化存储（基于 `etlib` `ETManagedSavedData`）

进度数据存储在世界存档 `Overworld` 的 `SavedData` 中，继承 `ETManagedSavedData` 并利用 `@AutoPersist` 直接走 MC 26.1.2 原生 `ValueOutput` / `ValueInput`：

```text
QuestProgressSavedData (Overworld SavedData)
├── teams: Map<UUID, QuestTeamData>        # 队伍/个人进度主表（单人模式自动对应个人默认队）
│   ├── teamId: UUID
│   ├── name: String
│   ├── members: Set<UUID>
│   ├── taskProgress: Map<String, Long>    # key = "<questId>#<taskId>", value = 当前进度
│   ├── completedQuests: Map<String, Long> # key = questId, value = 完成时间戳 (epochMillis)
│   └── teamClaimedRewards: Set<String>    # key = "<questId>#<rewardId>" (team_reward == true)
└── playerData: Map<UUID, PlayerQuestData>
    ├── teamId: UUID                       # 玩家当前所属队伍
    ├── claimedRewards: Set<String>        # 个人独立领取记录 (team_reward == false)
    └── pinnedQuests: Set<String>          # 玩家追踪/置顶的任务 ID
```

- **组队策略**：内置轻量 `Party` 模型（单人游玩时每个玩家默认拥有一个仅含自己的单人队，逻辑完全统一；多人可通过 `/etquest party create|invite|join|leave` 组队共享进度，并预留第三方组队模组适配接口）。
- **高性能事件检测**：
  - 服务端在加载任务包时建立**倒排索引**：`Map<Item, List<ItemTaskRef>>`、`Map<TagKey<Item>, List<ItemTaskRef>>`、`Map<EntityType<?>, List<KillTaskRef>>`。
  - 玩家背包变化/击杀/进入维度时，仅针对倒排索引命中的且当前处于 `AVAILABLE`/`IN_PROGRESS`（或 `flexible` 模式）的 Task 进行校验，避免每 tick 全量扫描所有任务。

### 4.2 网络同步协议（NeoForge CustomPayload）

| 方向 | Payload 名称 | 触发时机 | 负载内容 |
| --- | --- | --- | --- |
| **S2C** | `SyncQuestPackPayload` | 玩家登录 / 管理员或编辑器触发热重载 | 压缩后的任务包 JSON 快照（或分段传输）+ Pack Hash |
| **S2C** | `SyncProgressFullPayload` | 玩家登录 / 切换队伍 | 当前所属队伍的完整 `taskProgress`、`completedQuests` 及玩家 `claimedRewards` |
| **S2C** | `SyncProgressDeltaPayload` | 任意 Task 进度变化 / Quest 完成 / Reward 领取 | **增量单条更新**（`questId`, `taskId`, `newProgress`, `completedTimestamp`），极低带宽 |
| **C2S** | `SubmitTaskPayload` | 玩家在详情面板点击提交物品/流体/勾选 | `questId`, `taskId`（服务端二次校验玩家背包与前置条件，严禁信任客户端） |
| **C2S** | `ClaimRewardPayload` | 玩家领取单个/全部/多选一奖励 | `questId`, `rewardId`（或 `claimAll=true`）, `choiceIndex`（多选一时携带） |
| **C2S** | `PinQuestPayload` | 玩家置顶/取消置顶任务 | `questId`, `pinned` |
