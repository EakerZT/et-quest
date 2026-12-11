export interface IconRef {
  item?: string;
  texture?: string;
  count?: number;
}

export interface ItemTask {
  id: string;
  type: 'et_quest:item';
  title?: string;
  ingredient: { item?: string; tag?: string };
  count?: number;
  consume_items?: boolean;
  only_from_crafting?: boolean;
  match_components?: 'strict' | 'fuzzy' | 'ignore';
  optional_task?: boolean;
}

export interface FluidTask {
  id: string;
  type: 'et_quest:fluid';
  title?: string;
  fluid?: string;
  fluid_tag?: string;
  amount?: number;
  consume_fluid?: boolean;
  optional_task?: boolean;
}

export interface CheckmarkTask {
  id: string;
  type: 'et_quest:checkmark';
  title?: string;
  optional_task?: boolean;
}

export type QuestTask = ItemTask | FluidTask | CheckmarkTask;

export interface ItemReward {
  id?: string;
  type: 'et_quest:item';
  item: { id: string; count?: number };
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

export interface Quest {
  id: string;
  x: number;
  y: number;
  size?: number;
  shape?: string;
  icon?: IconRef;
  icon_scale?: number;
  title?: string;
  subtitle?: string;
  description?: string[];
  dependencies: string[];
  dependency_requirement?: 'all_completed' | 'one_completed' | 'all_started' | 'one_started';
  min_required_dependencies?: number;
  min_required_tasks?: number;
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
  tasks: QuestTask[];
  rewards: QuestReward[];
}

export interface Chapter {
  id: string;
  group?: string;
  order_index?: number;
  title?: string;
  subtitle?: string[];
  icon?: IconRef;
  default_quest_shape?: string;
  default_hide_dependency_lines?: boolean;
  always_invisible?: boolean;
  consume_items?: boolean;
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
  quest_count: number;
}

export interface ChapterGroup {
  id: string;
  title: string;
  order_index: number;
}

export interface PackSummary {
  config: Record<string, unknown>;
  chapter_groups: ChapterGroup[];
  reward_tables: Array<{ id: string; title?: string }>;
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
  name?: string;
  namespace?: string;
}
