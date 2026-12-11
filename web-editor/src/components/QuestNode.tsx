import { Handle, Position, type NodeProps } from '@xyflow/react';
import type { Quest } from '../types';
import { McIcon } from './McIcon';

export interface QuestNodeData extends Record<string, unknown> {
  quest: Quest;
  resolvedTitle: string;
  defaultShape: string;
}

export const QUEST_SHAPES = [
  'square',
  'rsquare',
  'circle',
  'diamond',
  'pentagon',
  'hexagon',
  'octagon',
  'gear',
  'heart',
  'none',
] as const;

function pickQuestIconItem(quest: Quest): string | undefined {
  if (quest.icon?.item) return quest.icon.item;
  for (const group of quest.task_groups ?? []) {
    if (group.type === 'et_quest:item') {
      for (const entry of group.entries ?? []) {
        if (entry.kind === 'item' && entry.item) {
          return entry.item;
        }
      }
    }
  }
  for (const reward of quest.rewards ?? []) {
    if (reward.type === 'et_quest:item' && reward.item?.id) {
      return reward.item.id;
    }
  }
  return 'minecraft:book';
}

function renderShapeSvg(shape: string, selected: boolean) {
  const fill = selected ? '#344767' : '#3a3f4b';
  const stroke = selected ? '#60a5fa' : '#7b8396';
  const sw = selected ? 4 : 3;

  switch (shape) {
    case 'none':
      return selected ? (
        <rect x="4" y="4" width="92" height="92" rx="6" fill="none" stroke={stroke} strokeDasharray="8 6" strokeWidth={sw} />
      ) : null;
    case 'rsquare':
      return <rect x="5" y="5" width="90" height="90" rx="18" fill={fill} stroke={stroke} strokeWidth={sw} />;
    case 'circle':
      return <circle cx="50" cy="50" r="45" fill={fill} stroke={stroke} strokeWidth={sw} />;
    case 'diamond':
      return <polygon points="50,4 96,50 50,96 4,50" fill={fill} stroke={stroke} strokeWidth={sw} />;
    case 'pentagon':
      return <polygon points="50,5 95,38 78,92 22,92 5,38" fill={fill} stroke={stroke} strokeWidth={sw} />;
    case 'hexagon':
      return <polygon points="50,4 92,27 92,73 50,96 8,73 8,27" fill={fill} stroke={stroke} strokeWidth={sw} />;
    case 'octagon':
      return <polygon points="31,5 69,5 95,31 95,69 69,95 31,95 5,69 5,31" fill={fill} stroke={stroke} strokeWidth={sw} />;
    case 'gear':
      return (
        <polygon
          points="42,4 58,4 61,16 71,20 82,13 91,22 84,33 88,43 96,46 96,58 84,61 80,71 87,82 78,91 67,84 57,88 54,96 42,96 39,84 29,80 18,87 9,78 16,67 12,57 4,54 4,42 16,39 20,29 13,18 22,9 33,16 43,12"
          fill={fill}
          stroke={stroke}
          strokeWidth={sw}
        />
      );
    case 'heart':
      return (
        <path
          d="M50,90 C46,86 10,62 10,34 C10,18 22,8 35,8 C43,8 48,13 50,18 C52,13 57,8 65,8 C78,8 90,18 90,34 C90,62 54,86 50,90 Z"
          fill={fill}
          stroke={stroke}
          strokeWidth={sw}
        />
      );
    case 'square':
    default:
      return <rect x="5" y="5" width="90" height="90" rx="2" fill={fill} stroke={stroke} strokeWidth={sw} />;
  }
}

export function QuestNode({ data, selected }: NodeProps) {
  const nodeData = data as QuestNodeData;
  const quest = nodeData.quest;
  const title = nodeData.resolvedTitle || quest.title || quest.id;
  const iconItem = pickQuestIconItem(quest);
  const shape = quest.shape || nodeData.defaultShape || 'square';
  const scale = Number.isFinite(quest.size) && quest.size! > 0 ? quest.size! : 1.0;
  const boxSize = Math.round(44 * scale);
  const iconSize = Math.max(16, Math.round(24 * scale * (quest.icon_scale ?? 1)));

  return (
    <div
      className={`quest-icon-node ${selected ? 'selected' : ''}`}
      style={{ width: boxSize, height: boxSize }}
      title={`${title}\n(${quest.id})`}
    >
      <Handle type="target" position={Position.Left} className="quest-handle" />
      <svg className="quest-shape-svg" viewBox="0 0 100 100" width={boxSize} height={boxSize}>
        {renderShapeSvg(shape, !!selected)}
      </svg>
      <div className="quest-icon-center">
        <McIcon kind="item" id={iconItem} size={iconSize} />
      </div>
      <Handle type="source" position={Position.Right} className="quest-handle" />
    </div>
  );
}
