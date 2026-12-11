import { Pencil, Plus, Trash2 } from 'lucide-react';
import { t, type UiLang } from '../i18n';
import type {
  ChoiceReward,
  FluidTask,
  ItemReward,
  ItemTask,
  Quest,
  QuestReward,
  QuestTask,
  XpReward,
} from '../types';
import { QUEST_SHAPES } from './QuestNode';
import { RegistryPickerButton } from './RegistryBrowserModal';

interface Props {
  uiLang: UiLang;
  packLocale: 'zh_cn' | 'en_us';
  quest: Quest;
  rewardTableIds: string[];
  activeLangMap: Record<string, string>;
  onUpdateActiveLangEntry: (key: string, value: string) => void;
  onRenameId: (oldId: string, newId: string) => void;
  onChange: (updated: Quest) => void;
  onDelete: () => void;
}

export function InspectorPanel({
  uiLang,
  packLocale,
  quest,
  rewardTableIds,
  activeLangMap,
  onUpdateActiveLangEntry,
  onRenameId,
  onChange,
  onDelete,
}: Props) {
  const update = (patch: Partial<Quest>) => onChange({ ...quest, ...patch });

  const handleRenameClick = () => {
    const promptMsg =
      uiLang === 'zh'
        ? `重命名任务 ID（将自动同步所有前置依赖与翻译键）：`
        : `Rename Quest ID (updates dependencies & translation keys automatically):`;
    const next = window.prompt(promptMsg, quest.id);
    if (!next) return;
    const clean = next.trim().toLowerCase();
    if (!clean || clean === quest.id) return;
    if (!/^[a-z0-9_./-]+$/.test(clean)) {
      window.alert(uiLang === 'zh' ? 'ID 只能包含小写字母、数字、_、-、.、/' : 'Invalid ID format.');
      return;
    }
    onRenameId(quest.id, clean);
  };

  const titleKey = quest.title?.startsWith('@') ? quest.title.slice(1) : null;

  const updateTask = (idx: number, next: QuestTask) => {
    const tasks = [...quest.tasks];
    tasks[idx] = next;
    update({ tasks });
  };

  const removeTask = (idx: number) => {
    update({ tasks: quest.tasks.filter((_, i) => i !== idx) });
  };

  const addTask = (kind: 'item' | 'fluid' | 'checkmark') => {
    const id = `task_${quest.tasks.length + 1}`;
    let task: QuestTask;
    if (kind === 'item') {
      task = {
        id,
        type: 'et_quest:item',
        title: '',
        ingredient: { item: 'minecraft:oak_log' },
        count: 1,
        consume_items: false,
      };
    } else if (kind === 'fluid') {
      task = {
        id,
        type: 'et_quest:fluid',
        title: '',
        fluid: 'minecraft:water',
        amount: 1000,
        consume_fluid: true,
      };
    } else {
      task = { id, type: 'et_quest:checkmark', title: 'Checkmark' };
    }
    update({ tasks: [...quest.tasks, task] });
  };

  const updateReward = (idx: number, next: QuestReward) => {
    const rewards = [...quest.rewards];
    rewards[idx] = next;
    update({ rewards });
  };

  const removeReward = (idx: number) => {
    update({ rewards: quest.rewards.filter((_, i) => i !== idx) });
  };

  const addReward = (kind: 'item' | 'xp' | 'choice') => {
    const id = `reward_${quest.rewards.length + 1}`;
    let reward: QuestReward;
    if (kind === 'item') {
      reward = { id, type: 'et_quest:item', item: { id: 'minecraft:diamond', count: 1 } };
    } else if (kind === 'xp') {
      reward = { id, type: 'et_quest:xp', xp: 50 };
    } else {
      reward = { id, type: 'et_quest:choice', table_id: rewardTableIds[0] ?? 'starter_materials' };
    }
    update({ rewards: [...quest.rewards, reward] });
  };

  return (
    <div className="inspector-right">
      <div className="section-title">
        <span>{t(uiLang, 'inspectorTitle')}</span>
        <button className="btn btn-danger btn-sm" onClick={onDelete}>
          <Trash2 size={12} /> {t(uiLang, 'delete')}
        </button>
      </div>

      <div>
        <div className="field">
          <label>{t(uiLang, 'questId')}</label>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <input value={quest.id} readOnly style={{ opacity: 0.85, fontFamily: 'ui-monospace, monospace' }} />
            <button className="btn btn-sm" onClick={handleRenameClick} title={uiLang === 'zh' ? '重命名 ID' : 'Rename ID'}>
              <Pencil size={11} /> {uiLang === 'zh' ? '重命名' : 'Rename'}
            </button>
          </div>
        </div>

        {/* Compact single-locale Title input */}
        <div className="field">
          <label>
            {uiLang === 'zh' ? '标题' : 'Title'} <span className="pill">{packLocale}</span>
          </label>
          {titleKey ? (
            <input
              value={activeLangMap[titleKey] ?? ''}
              placeholder={`@${titleKey}`}
              onChange={(e) => onUpdateActiveLangEntry(titleKey, e.target.value)}
            />
          ) : (
            <input value={quest.title ?? ''} onChange={(e) => update({ title: e.target.value })} />
          )}
        </div>

        <div className="field">
          <label>{t(uiLang, 'iconItem')}</label>
          <RegistryPickerButton
            uiLang={uiLang}
            kind="item"
            value={quest.icon?.item ?? ''}
            placeholder={t(uiLang, 'searchRegistry')}
            onChange={(item) => update({ icon: item ? { ...quest.icon, item } : undefined })}
          />
        </div>

        <div className="field-row">
          <div className="field">
            <label>{uiLang === 'zh' ? '节点形状' : 'Shape'}</label>
            <select
              value={quest.shape ?? ''}
              onChange={(e) => update({ shape: e.target.value || undefined })}
            >
              <option value="">{uiLang === 'zh' ? '(继承章节默认)' : '(Chapter Default)'}</option>
              {QUEST_SHAPES.map((sh) => (
                <option key={sh} value={sh}>
                  {sh}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label>{uiLang === 'zh' ? '节点大小' : 'Size'}</label>
            <input
              type="number"
              step="0.1"
              min="0.5"
              max="3.0"
              value={Number.isFinite(quest.size) ? quest.size : 1.0}
              onChange={(e) => update({ size: Math.max(0.5, Number(e.target.value) || 1.0) })}
            />
          </div>
        </div>

        <div className="field-row">
          <div className="field">
            <label>X</label>
            <input
              type="number"
              step="0.5"
              value={Number.isFinite(quest.x) ? quest.x : 0}
              onChange={(e) => update({ x: Number(e.target.value) || 0 })}
            />
          </div>
          <div className="field">
            <label>Y</label>
            <input
              type="number"
              step="0.5"
              value={Number.isFinite(quest.y) ? quest.y : 0}
              onChange={(e) => update({ y: Number(e.target.value) || 0 })}
            />
          </div>
        </div>

        <div className="field">
          <label>{t(uiLang, 'description')}</label>
          <textarea
            rows={3}
            value={(quest.description ?? []).join('\n')}
            onChange={(e) =>
              update({
                description: e.target.value ? e.target.value.split('\n') : [],
              })
            }
          />
        </div>

        <div className="checkbox-grid">
          <label className="checkbox-label">
            <input
              type="checkbox"
              checked={!!quest.hide_until_deps_complete}
              onChange={(e) => update({ hide_until_deps_complete: e.target.checked })}
            />
            {t(uiLang, 'hideUntilDeps')}
          </label>
          <label className="checkbox-label">
            <input
              type="checkbox"
              checked={!!quest.optional}
              onChange={(e) => update({ optional: e.target.checked })}
            />
            {t(uiLang, 'optional')}
          </label>
          <label className="checkbox-label">
            <input
              type="checkbox"
              checked={!!quest.can_repeat}
              onChange={(e) => update({ can_repeat: e.target.checked })}
            />
            {t(uiLang, 'repeatable')}
          </label>
          <label className="checkbox-label">
            <input
              type="checkbox"
              checked={!!quest.disable_toast}
              onChange={(e) => update({ disable_toast: e.target.checked })}
            />
            {t(uiLang, 'disableToast')}
          </label>
        </div>
      </div>

      {/* Tasks */}
      <div>
        <div className="section-title">
          <span>
            {t(uiLang, 'tasks')} ({quest.tasks.length})
          </span>
          <div style={{ display: 'flex', gap: 4 }}>
            <button className="btn btn-sm" onClick={() => addTask('item')}>
              <Plus size={11} /> {t(uiLang, 'item')}
            </button>
            <button className="btn btn-sm" onClick={() => addTask('fluid')}>
              <Plus size={11} /> {t(uiLang, 'fluid')}
            </button>
            <button className="btn btn-sm" onClick={() => addTask('checkmark')}>
              <Plus size={11} /> {t(uiLang, 'check')}
            </button>
          </div>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          {quest.tasks.map((task, idx) => (
            <div key={idx} className="card">
              <div className="card-header">
                <span>{task.type}</span>
                <button className="btn btn-danger btn-sm" onClick={() => removeTask(idx)}>
                  <Trash2 size={11} />
                </button>
              </div>
              <div className="field-row">
                <div className="field">
                  <label>{t(uiLang, 'taskId')}</label>
                  <input value={task.id} onChange={(e) => updateTask(idx, { ...task, id: e.target.value })} />
                </div>
                <div className="field">
                  <label>{t(uiLang, 'title')}</label>
                  <input
                    value={task.title ?? ''}
                    onChange={(e) => updateTask(idx, { ...task, title: e.target.value })}
                  />
                </div>
              </div>

              {task.type === 'et_quest:item' && (
                <ItemTaskFields uiLang={uiLang} task={task} onChange={(next) => updateTask(idx, next)} />
              )}
              {task.type === 'et_quest:fluid' && (
                <FluidTaskFields uiLang={uiLang} task={task} onChange={(next) => updateTask(idx, next)} />
              )}
            </div>
          ))}
        </div>
      </div>

      {/* Rewards */}
      <div>
        <div className="section-title">
          <span>
            {t(uiLang, 'rewards')} ({quest.rewards.length})
          </span>
          <div style={{ display: 'flex', gap: 4 }}>
            <button className="btn btn-sm" onClick={() => addReward('item')}>
              <Plus size={11} /> {t(uiLang, 'item')}
            </button>
            <button className="btn btn-sm" onClick={() => addReward('xp')}>
              <Plus size={11} /> {t(uiLang, 'xp')}
            </button>
            <button className="btn btn-sm" onClick={() => addReward('choice')}>
              <Plus size={11} /> {t(uiLang, 'choice')}
            </button>
          </div>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          {quest.rewards.map((reward, idx) => (
            <div key={idx} className="card">
              <div className="card-header">
                <span>{reward.type}</span>
                <button className="btn btn-danger btn-sm" onClick={() => removeReward(idx)}>
                  <Trash2 size={11} />
                </button>
              </div>
              {reward.type === 'et_quest:item' && (
                <ItemRewardFields uiLang={uiLang} reward={reward} onChange={(next) => updateReward(idx, next)} />
              )}
              {reward.type === 'et_quest:xp' && (
                <XpRewardFields uiLang={uiLang} reward={reward} onChange={(next) => updateReward(idx, next)} />
              )}
              {reward.type === 'et_quest:choice' && (
                <ChoiceRewardFields
                  uiLang={uiLang}
                  reward={reward}
                  tableIds={rewardTableIds}
                  onChange={(next) => updateReward(idx, next)}
                />
              )}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

function ItemTaskFields({
  uiLang,
  task,
  onChange,
}: {
  uiLang: UiLang;
  task: ItemTask;
  onChange: (t: ItemTask) => void;
}) {
  const isTag = !!task.ingredient.tag && !task.ingredient.item;
  return (
    <>
      <div className="field-row">
        <div className="field">
          <label>{t(uiLang, 'matchMode')}</label>
          <select
            value={isTag ? 'tag' : 'item'}
            onChange={(e) =>
              onChange({
                ...task,
                ingredient:
                  e.target.value === 'tag'
                    ? { tag: task.ingredient.tag ?? 'minecraft:logs' }
                    : { item: task.ingredient.item ?? 'minecraft:oak_log' },
              })
            }
          >
            <option value="item">{t(uiLang, 'exactItem')}</option>
            <option value="tag">{t(uiLang, 'itemTag')}</option>
          </select>
        </div>
        <div className="field">
          <label>{t(uiLang, 'count')}</label>
          <input
            type="number"
            min={1}
            value={task.count ?? 1}
            onChange={(e) => onChange({ ...task, count: Math.max(1, Number(e.target.value) || 1) })}
          />
        </div>
      </div>
      <div className="field">
        <label>{isTag ? t(uiLang, 'tagId') : t(uiLang, 'itemId')}</label>
        <RegistryPickerButton
          uiLang={uiLang}
          kind={isTag ? 'item_tag' : 'item'}
          value={isTag ? task.ingredient.tag ?? '' : task.ingredient.item ?? ''}
          placeholder={t(uiLang, 'searchRegistry')}
          onChange={(val) =>
            onChange({
              ...task,
              ingredient: isTag ? { tag: val } : { item: val },
            })
          }
        />
      </div>
      <label className="checkbox-label">
        <input
          type="checkbox"
          checked={!!task.consume_items}
          onChange={(e) => onChange({ ...task, consume_items: e.target.checked })}
        />
        {t(uiLang, 'consumeItems')}
      </label>
    </>
  );
}

function FluidTaskFields({
  uiLang,
  task,
  onChange,
}: {
  uiLang: UiLang;
  task: FluidTask;
  onChange: (t: FluidTask) => void;
}) {
  return (
    <>
      <div className="field">
        <label>{t(uiLang, 'fluidId')}</label>
        <RegistryPickerButton
          uiLang={uiLang}
          kind="fluid"
          value={task.fluid ?? ''}
          placeholder={t(uiLang, 'searchRegistry')}
          onChange={(fluid) => onChange({ ...task, fluid, fluid_tag: undefined })}
        />
      </div>
      <div className="field-row">
        <div className="field">
          <label>{t(uiLang, 'amountMb')}</label>
          <input
            type="number"
            min={1}
            value={task.amount ?? 1000}
            onChange={(e) => onChange({ ...task, amount: Math.max(1, Number(e.target.value) || 1000) })}
          />
        </div>
        <label className="checkbox-label" style={{ marginTop: 14 }}>
          <input
            type="checkbox"
            checked={task.consume_fluid ?? true}
            onChange={(e) => onChange({ ...task, consume_fluid: e.target.checked })}
          />
          {t(uiLang, 'consumeFluid')}
        </label>
      </div>
    </>
  );
}

function ItemRewardFields({
  uiLang,
  reward,
  onChange,
}: {
  uiLang: UiLang;
  reward: ItemReward;
  onChange: (r: ItemReward) => void;
}) {
  return (
    <div className="field-row">
      <div className="field">
        <label>{t(uiLang, 'itemId')}</label>
        <RegistryPickerButton
          uiLang={uiLang}
          kind="item"
          value={reward.item.id}
          placeholder={t(uiLang, 'searchRegistry')}
          onChange={(id) => onChange({ ...reward, item: { ...reward.item, id } })}
        />
      </div>
      <div className="field">
        <label>{t(uiLang, 'count')}</label>
        <input
          type="number"
          min={1}
          value={reward.item.count ?? 1}
          onChange={(e) =>
            onChange({ ...reward, item: { ...reward.item, count: Math.max(1, Number(e.target.value) || 1) } })
          }
        />
      </div>
    </div>
  );
}

function XpRewardFields({
  uiLang,
  reward,
  onChange,
}: {
  uiLang: UiLang;
  reward: XpReward;
  onChange: (r: XpReward) => void;
}) {
  return (
    <div className="field-row">
      <div className="field">
        <label>{t(uiLang, 'xpPoints')}</label>
        <input
          type="number"
          min={0}
          value={reward.xp ?? 0}
          onChange={(e) => onChange({ ...reward, xp: Math.max(0, Number(e.target.value) || 0) })}
        />
      </div>
      <div className="field">
        <label>{t(uiLang, 'xpLevels')}</label>
        <input
          type="number"
          min={0}
          value={reward.xp_levels ?? 0}
          onChange={(e) => onChange({ ...reward, xp_levels: Math.max(0, Number(e.target.value) || 0) })}
        />
      </div>
    </div>
  );
}

function ChoiceRewardFields({
  uiLang,
  reward,
  tableIds,
  onChange,
}: {
  uiLang: UiLang;
  reward: ChoiceReward;
  tableIds: string[];
  onChange: (r: ChoiceReward) => void;
}) {
  return (
    <div className="field">
      <label>{t(uiLang, 'rewardTableId')}</label>
      <input
        list="reward-table-ids"
        value={reward.table_id}
        onChange={(e) => onChange({ ...reward, table_id: e.target.value })}
      />
      <datalist id="reward-table-ids">
        {tableIds.map((id) => (
          <option key={id} value={id} />
        ))}
      </datalist>
    </div>
  );
}
