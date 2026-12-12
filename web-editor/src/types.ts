export interface IconRef {
  item?: string;
  texture?: string;
  count?: number;
  components?: Record<string, unknown>;
}

export type MatchComponentsMode = 'strict' | 'fuzzy' | 'ignore';

export interface ResourceEntry {
  kind: 'item' | 'fluid';
  item?: string;
  tag?: string;
  fluid?: string;
  fluid_tag?: string;
  components?: Record<string, unknown>;
  count?: number;
  match_components?: MatchComponentsMode;
}

export interface CheckTaskGroup {
  id: string;
  type: 'et_quest:check';
  text?: string;
  optional?: boolean;
}

export interface ItemTaskGroup {
  id: string;
  type: 'et_quest:item';
  entries: ResourceEntry[];
  consume?: boolean;
  optional?: boolean;
}

export interface DimensionTaskGroup {
  id: string;
  type: 'et_quest:dimension';
  dimension: string;
  optional?: boolean;
}

export interface BiomeTaskGroup {
  id: string;
  type: 'et_quest:biome';
  biome?: string;
  biome_tag?: string;
  optional?: boolean;
}

export type TaskGroup = CheckTaskGroup | ItemTaskGroup | DimensionTaskGroup | BiomeTaskGroup;

export interface ItemReward {
  id?: string;
  type: 'et_quest:item';
  item: { id: string; count?: number; components?: Record<string, unknown> };
  random_bonus?: number;
  team_reward?: boolean;
  auto_claim?: 'default' | 'disabled' | 'enabled' | 'no_toast';
  exclude_from_claim_all?: boolean;
}

export interface XpReward {
  id?: string;
  type: 'et_quest:xp';
  xp?: number;
  xp_levels?: number;
  team_reward?: boolean;
  auto_claim?: 'default' | 'disabled' | 'enabled' | 'no_toast';
  exclude_from_claim_all?: boolean;
}

export interface ChoiceReward {
  id?: string;
  type: 'et_quest:choice';
  table_id: string;
  team_reward?: boolean;
  auto_claim?: 'default' | 'disabled' | 'enabled' | 'no_toast';
  exclude_from_claim_all?: boolean;
}

export type QuestReward = ItemReward | XpReward | ChoiceReward;

export interface QuestDependency {
  id: string;
  hide_line?: boolean;
}

export interface AllQuestOption {
  id: string;
  chapter_id: string;
  chapter_title: string;
  title: string;
  icon?: IconRef;
}

export interface Quest {
  id: string;
  x: number;
  y: number;
  size?: number;
  shape?: string;
  icon?: IconRef;
  icon_scale?: number;
  title?: string;
  description?: string[];
  dependencies: QuestDependency[];
  dependency_requirement?: 'all_completed' | 'one_completed' | 'all_started' | 'one_started';
  min_required_dependencies?: number;
  hide_until_deps_complete?: boolean;
  hide_until_deps_visible?: boolean;
  hide_dependency_lines?: boolean;
  invisible?: boolean;
  invisible_until_tasks?: number;
  optional?: boolean;
  can_repeat?: boolean;
  progression_mode?: 'default' | 'linear' | 'flexible';
  disable_toast?: boolean;
  hide_text_until_complete?: boolean;
  task_groups: TaskGroup[];
  rewards: QuestReward[];
}

export interface Chapter {
  id: string;
  group?: string;
  order_index?: number;
  title?: string;
  icon?: IconRef;
  default_quest_shape?: string;
  default_hide_dependency_lines?: boolean;
  always_invisible?: boolean;
  auto_pin?: boolean;
  images?: unknown[];
  quest_links?: unknown[];
  quests: Quest[];
}

export interface ChapterSummary {
  id: string;
  group: string;
  order_index: number;
  title: string;
  icon?: IconRef;
  quest_count: number;
}

export interface ChapterGroup {
  id: string;
  title: string;
  order_index: number;
}

export interface RewardTable {
  id: string;
  title?: string;
  icon?: IconRef;
  empty_weight?: number;
  loot_size?: number;
  use_title?: boolean;
  rewards: Array<{ weight: number; reward: QuestReward }>;
}

export interface PackSummary {
  config: Record<string, unknown>;
  chapter_groups: ChapterGroup[];
  reward_tables: RewardTable[];
  chapters: ChapterSummary[];
  pack_hash: string;
}

export interface ValidationIssue {
  severity: 'ERROR' | 'WARNING';
  code: string;
  target_id: string;
  message: string;
}

export interface ValidationResponse {
  ok: boolean;
  pack_hash: string;
  issues: ValidationIssue[];
}

export interface RegistryEntry {
  id: string;
  namespace?: string;
  name?: string;
  components?: Record<string, unknown>;
}
