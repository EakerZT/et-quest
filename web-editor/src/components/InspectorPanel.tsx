import { useEffect, useState } from 'react';
import { ArrowDown, ArrowUp, Pencil, Plus, Trash2, X } from 'lucide-react';
import { t, type UiLang } from '../i18n';
import type {
  AllQuestOption,
  BiomeTaskGroup,
  CheckTaskGroup,
  ChoiceReward,
  DimensionTaskGroup,
  ItemReward,
  ItemTaskGroup,
  MatchComponentsMode,
  Quest,
  QuestDependency,
  QuestReward,
  ResourceEntry,
  TaskGroup,
  XpReward,
} from '../types';
import { QUEST_SHAPES } from './QuestNode';
import { RegistryPickerButton } from './RegistryBrowserModal';

interface Props {
  uiLang: UiLang;
  packLocale: 'zh_cn' | 'en_us';
  chapterId: string;
  quest: Quest;
  allQuests: AllQuestOption[];
  rewardTableIds: string[];
  activeLangMap: Record<string, string>;
  resolveText: (raw?: string) => string;
  onUpdateActiveLangEntry: (key: string, value: string) => void;
  onRenameId: (oldId: string, newId: string) => void;
  onChange: (updated: Quest) => void;
  onDelete: () => void;
  onClose: () => void;
}

function generateGroupId(existing: Set<string>): string {
  for (let tries = 0; tries < 20; tries++) {
    const rand = Math.floor(Math.random() * 0xffffffff)
      .toString(16)
      .padStart(8, '0');
    const id = `g_${rand}`;
    if (!existing.has(id)) return id;
  }
  return `g_${Date.now().toString(16)}`;
}

export function InspectorPanel({
  uiLang,
  packLocale,
  chapterId,
  quest,
  allQuests,
  rewardTableIds,
  activeLangMap,
  resolveText,
  onUpdateActiveLangEntry,
  onRenameId,
  onChange,
  onDelete,
  onClose,
}: Props) {
  const update = (patch: Partial<Quest>) => onChange({ ...quest, ...patch });
  const taskGroups = quest.task_groups ?? [];
  const dependencies = quest.dependencies ?? [];
  const [depQuery, setDepQuery] = useState('');
  const [depPickerOpen, setDepPickerOpen] = useState(false);

  const questLookup = new Map(allQuests.map((q) => [q.id, q]));
  const existingDepIds = new Set(dependencies.map((d) => d.id));
  const depCandidates = allQuests.filter((q) => {
    if (q.id === quest.id || existingDepIds.has(q.id)) return false;
    const kw = depQuery.trim().toLowerCase();
    if (!kw) return true;
    const qTitle = resolveText(q.title).toLowerCase();
    const chTitle = resolveText(q.chapter_title).toLowerCase();
    return (
      q.id.toLowerCase().includes(kw) ||
      qTitle.includes(kw) ||
      q.chapter_id.toLowerCase().includes(kw) ||
      chTitle.includes(kw)
    );
  });

  const addDependency = (target: AllQuestOption) => {
    const sameChapter = target.chapter_id === chapterId;
    const nextDep: QuestDependency = {
      id: target.id,
      hide_line: sameChapter,
    };
    update({ dependencies: [...dependencies, nextDep] });
    setDepQuery('');
    setDepPickerOpen(false);
  };

  const toggleDependencyHideLine = (depId: string, hideLine: boolean) => {
    update({
      dependencies: dependencies.map((d) => (d.id === depId ? { ...d, hide_line: hideLine } : d)),
    });
  };

  const removeDependency = (depId: string) => {
    update({
      dependencies: dependencies.filter((d) => d.id !== depId),
    });
  };

  const currentDepMode: 'all_completed' | 'one_completed' =
    quest.dependency_requirement === 'one_completed' || quest.dependency_requirement === 'one_started'
      ? 'one_completed'
      : 'all_completed';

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

  const updateGroup = (idx: number, next: TaskGroup) => {
    const copy = [...taskGroups];
    copy[idx] = next;
    update({ task_groups: copy });
  };

  const removeGroup = (idx: number) => {
    update({ task_groups: taskGroups.filter((_, i) => i !== idx) });
  };

  const moveGroup = (idx: number, delta: -1 | 1) => {
    const target = idx + delta;
    if (target < 0 || target >= taskGroups.length) return;
    const copy = [...taskGroups];
    const [moved] = copy.splice(idx, 1);
    copy.splice(target, 0, moved);
    update({ task_groups: copy });
  };

  const addGroup = (kind: 'check' | 'item' | 'dimension' | 'biome') => {
    const existingIds = new Set(taskGroups.map((g) => g.id));
    const id = generateGroupId(existingIds);
    let group: TaskGroup;
    if (kind === 'check') {
      group = {
        id,
        type: 'et_quest:check',
        text: uiLang === 'zh' ? '我已阅读并确认' : 'Confirmed',
        optional: false,
      };
    } else if (kind === 'item') {
      group = {
        id,
        type: 'et_quest:item',
        entries: [{ kind: 'item', item: 'minecraft:oak_log', count: 1, match_components: 'fuzzy' }],
        consume: false,
        optional: false,
      };
    } else if (kind === 'dimension') {
      group = {
        id,
        type: 'et_quest:dimension',
        dimension: 'minecraft:the_nether',
        optional: false,
      };
    } else {
      group = {
        id,
        type: 'et_quest:biome',
        biome: 'minecraft:plains',
        optional: false,
      };
    }
    update({ task_groups: [...taskGroups, group] });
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

  const groupTypeLabel = (group: TaskGroup) => {
    switch (group.type) {
      case 'et_quest:check':
        return uiLang === 'zh' ? '选择确认' : 'Check';
      case 'et_quest:item':
        return uiLang === 'zh' ? '物品/流体' : 'Items/Fluids';
      case 'et_quest:dimension':
        return uiLang === 'zh' ? '维度' : 'Dimension';
      case 'et_quest:biome':
        return uiLang === 'zh' ? '群系' : 'Biome';
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal-panel inspector-modal"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="modal-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
            <strong>{t(uiLang, 'inspectorTitle')}</strong>
            <code className="pill" style={{ fontSize: 11, color: '#93c5fd' }}>
              {quest.id}
            </code>
            <span className="pill">{packLocale}</span>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <button className="btn btn-danger btn-sm" onClick={onDelete}>
              <Trash2 size={12} /> {t(uiLang, 'delete')}
            </button>
            <button className="btn btn-sm" onClick={onClose} title={t(uiLang, 'close')}>
              <X size={13} />
            </button>
          </div>
        </div>

        <div className="modal-body inspector-modal-body">
          <div className="inspector-col-left">
        <div className="field">
          <label>{t(uiLang, 'questId')}</label>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <input value={quest.id} readOnly style={{ opacity: 0.85, fontFamily: 'ui-monospace, monospace' }} />
            <button className="btn btn-sm" onClick={handleRenameClick} title={uiLang === 'zh' ? '重命名 ID' : 'Rename ID'}>
              <Pencil size={11} /> {uiLang === 'zh' ? '重命名' : 'Rename'}
            </button>
          </div>
        </div>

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
            components={quest.icon?.components}
            placeholder={t(uiLang, 'searchRegistry')}
            onChange={(item, components) =>
              update({
                icon: item
                  ? {
                      ...quest.icon,
                      item,
                      components: components && Object.keys(components).length > 0 ? components : undefined,
                    }
                  : undefined,
              })
            }
          />
          {quest.icon?.components && Object.keys(quest.icon.components).length > 0 && (
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginTop: 4 }}>
              <span className="pill" title={JSON.stringify(quest.icon.components, null, 2)}>
                {uiLang === 'zh'
                  ? `已附带 ${Object.keys(quest.icon.components).length} 项数据组件`
                  : `${Object.keys(quest.icon.components).length} data component(s)`}
              </span>
              <button
                type="button"
                className="btn btn-sm"
                onClick={() => update({ icon: quest.icon ? { ...quest.icon, components: undefined } : undefined })}
              >
                {uiLang === 'zh' ? '清除组件' : 'Clear'}
              </button>
            </div>
          )}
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

          <div className="inspector-col-right">
      {/* Dependencies */}
      <div>
        <div className="section-title" style={{ flexWrap: 'wrap', gap: 6 }}>
          <span>
            {uiLang === 'zh' ? '前置依赖' : 'Dependencies'} ({dependencies.length})
          </span>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <span style={{ fontSize: 11, color: 'var(--muted)', textTransform: 'none' }}>
              {uiLang === 'zh' ? '依赖模式' : 'Mode'}:
            </span>
            <select
              style={{
                background: 'var(--bg-0)',
                color: 'var(--text)',
                border: '1px solid var(--border)',
                borderRadius: 5,
                padding: '2px 6px',
                fontSize: 11,
              }}
              value={currentDepMode}
              onChange={(e) =>
                update({ dependency_requirement: e.target.value as 'all_completed' | 'one_completed' })
              }
            >
              <option value="all_completed">
                {uiLang === 'zh' ? '全部完成 (AND)' : 'All Completed (AND)'}
              </option>
              <option value="one_completed">
                {uiLang === 'zh' ? '任选其一 (OR)' : 'Any One (OR)'}
              </option>
            </select>
          </div>
        </div>

        <div className="card" style={{ gap: 6 }}>
          {dependencies.length > 0 ? (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
              {dependencies.map((dep) => {
                const info = questLookup.get(dep.id);
                const depTitle = info ? resolveText(info.title) || info.id : dep.id;
                const depChapterId = info?.chapter_id;
                const isCrossChapter = !!depChapterId && depChapterId !== chapterId;
                const depChapterLabel = info ? resolveText(info.chapter_title) || info.chapter_id : '';
                return (
                  <div
                    key={dep.id}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 6,
                      background: '#181c24',
                      border: `1px solid ${isCrossChapter ? '#6d4aff' : '#2e3442'}`,
                      borderRadius: 5,
                      padding: '5px 8px',
                    }}
                  >
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontSize: 12, fontWeight: 500, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        {depTitle}
                      </div>
                      <div style={{ fontSize: 10, color: 'var(--muted)', display: 'flex', alignItems: 'center', gap: 5, flexWrap: 'wrap' }}>
                        <span style={{ fontFamily: 'ui-monospace, monospace' }}>{dep.id}</span>
                        {isCrossChapter && (
                          <span className="pill" style={{ color: '#c4b5fd', borderColor: '#6d4aff' }}>
                            {uiLang === 'zh' ? `跨章节: ${depChapterLabel}` : `Cross: ${depChapterLabel}`}
                          </span>
                        )}
                      </div>
                    </div>

                    {!isCrossChapter ? (
                      <label className="checkbox-label" style={{ fontSize: 11, whiteSpace: 'nowrap' }}>
                        <input
                          type="checkbox"
                          checked={!!dep.hide_line}
                          onChange={(e) => toggleDependencyHideLine(dep.id, e.target.checked)}
                        />
                        {uiLang === 'zh' ? '不显示线条' : 'Hide line'}
                      </label>
                    ) : (
                      <span style={{ fontSize: 10, color: 'var(--muted)', whiteSpace: 'nowrap' }}>
                        {uiLang === 'zh' ? '跨章节无线条' : 'No line'}
                      </span>
                    )}

                    <button
                      type="button"
                      className="btn btn-danger btn-sm"
                      onClick={() => removeDependency(dep.id)}
                      title={uiLang === 'zh' ? '移除依赖' : 'Remove dependency'}
                    >
                      <Trash2 size={10} />
                    </button>
                  </div>
                );
              })}
            </div>
          ) : (
            <div style={{ fontSize: 11, color: 'var(--muted)' }}>
              {uiLang === 'zh'
                ? '暂无前置依赖（可在画布拖线连接，按住 Shift 拖线为隐藏线条，或在下方搜索添加本章节/跨章节依赖）'
                : 'No prerequisites yet (drag on canvas, Shift-drag for hidden line, or search below to add)'}
            </div>
          )}

          <div className="picker-dropdown">
            <input
              value={depQuery}
              placeholder={
                uiLang === 'zh'
                  ? '+ 搜索并添加前置任务（支持跨章节，同章节默认不显示线条）...'
                  : '+ Search & add prerequisite quest (supports cross-chapter)...'
              }
              onFocus={() => setDepPickerOpen(true)}
              onBlur={() => setTimeout(() => setDepPickerOpen(false), 160)}
              onChange={(e) => {
                setDepQuery(e.target.value);
                setDepPickerOpen(true);
              }}
            />
            {depPickerOpen && (
              <div className="picker-list">
                {depCandidates.slice(0, 40).map((cand) => {
                  const isCross = cand.chapter_id !== chapterId;
                  const titleText = resolveText(cand.title) || cand.id;
                  const chText = resolveText(cand.chapter_title) || cand.chapter_id;
                  return (
                    <div
                      key={cand.id}
                      className="picker-option"
                      onMouseDown={(e) => {
                        e.preventDefault();
                        addDependency(cand);
                      }}
                    >
                      <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        <strong>{titleText}</strong>{' '}
                        <span style={{ color: 'var(--muted)', fontFamily: 'ui-monospace, monospace', fontSize: 10 }}>
                          ({cand.id})
                        </span>
                      </span>
                      <span
                        className="pill"
                        style={{
                          fontSize: 10,
                          flexShrink: 0,
                          color: isCross ? '#c4b5fd' : '#93c5fd',
                          borderColor: isCross ? '#6d4aff' : '#3b5278',
                        }}
                      >
                        {chText}
                      </span>
                    </div>
                  );
                })}
                {depCandidates.length === 0 && (
                  <div style={{ padding: '6px 8px', fontSize: 11, color: 'var(--muted)' }}>
                    {uiLang === 'zh' ? '无可选任务' : 'No matching quests'}
                  </div>
                )}
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Ordered Task Groups */}
      <div>
        <div className="section-title" style={{ flexWrap: 'wrap', gap: 4 }}>
          <span>
            {uiLang === 'zh' ? '任务分组' : 'Task Groups'} ({taskGroups.length})
          </span>
          <div style={{ display: 'flex', gap: 3, flexWrap: 'wrap' }}>
            <button className="btn btn-sm" onClick={() => addGroup('item')}>
              <Plus size={11} /> {uiLang === 'zh' ? '物品' : 'Item'}
            </button>
            <button className="btn btn-sm" onClick={() => addGroup('check')}>
              <Plus size={11} /> {uiLang === 'zh' ? '选择' : 'Check'}
            </button>
            <button className="btn btn-sm" onClick={() => addGroup('dimension')}>
              <Plus size={11} /> {uiLang === 'zh' ? '维度' : 'Dim'}
            </button>
            <button className="btn btn-sm" onClick={() => addGroup('biome')}>
              <Plus size={11} /> {uiLang === 'zh' ? '群系' : 'Biome'}
            </button>
          </div>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          {taskGroups.map((group, idx) => (
            <div key={group.id || idx} className="card">
              <div className="card-header">
                <span style={{ fontWeight: 600 }}>
                  {idx + 1}. {groupTypeLabel(group)}
                </span>
                <div style={{ display: 'flex', gap: 3 }}>
                  <button
                    className="btn btn-sm"
                    disabled={idx === 0}
                    onClick={() => moveGroup(idx, -1)}
                    title={uiLang === 'zh' ? '上移' : 'Move Up'}
                  >
                    <ArrowUp size={11} />
                  </button>
                  <button
                    className="btn btn-sm"
                    disabled={idx === taskGroups.length - 1}
                    onClick={() => moveGroup(idx, 1)}
                    title={uiLang === 'zh' ? '下移' : 'Move Down'}
                  >
                    <ArrowDown size={11} />
                  </button>
                  <button className="btn btn-danger btn-sm" onClick={() => removeGroup(idx)}>
                    <Trash2 size={11} />
                  </button>
                </div>
              </div>

              {group.type === 'et_quest:check' && (
                <CheckGroupFields uiLang={uiLang} group={group} onChange={(next) => updateGroup(idx, next)} />
              )}
              {group.type === 'et_quest:item' && (
                <ItemGroupFields uiLang={uiLang} group={group} onChange={(next) => updateGroup(idx, next)} />
              )}
              {group.type === 'et_quest:dimension' && (
                <DimensionGroupFields uiLang={uiLang} group={group} onChange={(next) => updateGroup(idx, next)} />
              )}
              {group.type === 'et_quest:biome' && (
                <BiomeGroupFields uiLang={uiLang} group={group} onChange={(next) => updateGroup(idx, next)} />
              )}

              <label className="checkbox-label" style={{ marginTop: 4 }}>
                <input
                  type="checkbox"
                  checked={!!group.optional}
                  onChange={(e) => updateGroup(idx, { ...group, optional: e.target.checked })}
                />
                {uiLang === 'zh' ? '可选分组（跳过必选校验）' : 'Optional group (skipped in required check)'}
              </label>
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
        </div>

        <div className="modal-footer">
          <span style={{ fontSize: 11, color: 'var(--muted)' }}>
            {uiLang === 'zh'
              ? '修改会实时应用到当前章节草稿，别忘了点击顶部“保存并热重载”写入磁盘'
              : 'Changes apply to the draft immediately; click "Save & Reload" in the top bar to write to disk'}
          </span>
          <button className="btn btn-primary" onClick={onClose}>
            {uiLang === 'zh' ? '完成' : 'Done'}
          </button>
        </div>
      </div>
    </div>
  );
}

function CheckGroupFields({
  uiLang,
  group,
  onChange,
}: {
  uiLang: UiLang;
  group: CheckTaskGroup;
  onChange: (g: CheckTaskGroup) => void;
}) {
  return (
    <div className="field" style={{ marginBottom: 2 }}>
      <label>{uiLang === 'zh' ? '勾选说明文字' : 'Checkbox Text'}</label>
      <textarea
        rows={2}
        value={group.text ?? ''}
        onChange={(e) => onChange({ ...group, text: e.target.value })}
      />
    </div>
  );
}

function ItemGroupFields({
  uiLang,
  group,
  onChange,
}: {
  uiLang: UiLang;
  group: ItemTaskGroup;
  onChange: (g: ItemTaskGroup) => void;
}) {
  const entries = group.entries ?? [];

  const updateEntry = (idx: number, next: ResourceEntry) => {
    const copy = [...entries];
    copy[idx] = next;
    onChange({ ...group, entries: copy });
  };

  const removeEntry = (idx: number) => {
    onChange({ ...group, entries: entries.filter((_, i) => i !== idx) });
  };

  const addEntry = (kind: 'item' | 'fluid') => {
    const entry: ResourceEntry =
      kind === 'item'
        ? { kind: 'item', item: 'minecraft:iron_ingot', count: 1, match_components: 'fuzzy' }
        : { kind: 'fluid', fluid: 'minecraft:water', count: 1000, match_components: 'fuzzy' };
    onChange({ ...group, entries: [...entries, entry] });
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 4 }}>
        <label className="checkbox-label">
          <input
            type="checkbox"
            checked={!!group.consume}
            onChange={(e) => onChange({ ...group, consume: e.target.checked })}
          />
          {uiLang === 'zh' ? '消耗物品/流体' : 'Consume'}
        </label>
        <div style={{ display: 'flex', gap: 3 }}>
          <button className="btn btn-sm" onClick={() => addEntry('item')}>
            <Plus size={10} /> {uiLang === 'zh' ? '物品' : 'Item'}
          </button>
          <button className="btn btn-sm" onClick={() => addEntry('fluid')}>
            <Plus size={10} /> {uiLang === 'zh' ? '流体' : 'Fluid'}
          </button>
        </div>
      </div>

      {entries.map((entry, idx) => (
        <ResourceEntryEditor
          key={idx}
          uiLang={uiLang}
          entry={entry}
          onChange={(next) => updateEntry(idx, next)}
          onRemove={() => removeEntry(idx)}
        />
      ))}
    </div>
  );
}

function ResourceEntryEditor({
  uiLang,
  entry,
  onChange,
  onRemove,
}: {
  uiLang: UiLang;
  entry: ResourceEntry;
  onChange: (e: ResourceEntry) => void;
  onRemove: () => void;
}) {
  const isItem = entry.kind !== 'fluid';
  const isTag = isItem ? !!entry.tag && !entry.item : !!entry.fluid_tag && !entry.fluid;
  const [compOpen, setCompOpen] = useState(!!entry.components && Object.keys(entry.components).length > 0);
  const [compText, setCompText] = useState(() =>
    entry.components && Object.keys(entry.components).length > 0 ? JSON.stringify(entry.components, null, 2) : ''
  );
  const [compErr, setCompErr] = useState('');

  const entryCompJson =
    entry.components && Object.keys(entry.components).length > 0 ? JSON.stringify(entry.components, null, 2) : '';

  useEffect(() => {
    setCompText(entryCompJson);
    setCompErr('');
    if (entryCompJson) setCompOpen(true);
  }, [entryCompJson]);

  const handleCompChange = (raw: string) => {
    setCompText(raw);
    if (!raw.trim()) {
      setCompErr('');
      onChange({ ...entry, components: undefined });
      return;
    }
    try {
      const parsed = JSON.parse(raw);
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        setCompErr('');
        onChange({ ...entry, components: parsed });
      } else {
        setCompErr(uiLang === 'zh' ? '必须是 JSON 对象' : 'Must be a JSON object');
      }
    } catch {
      setCompErr(uiLang === 'zh' ? 'JSON 语法错误' : 'Invalid JSON');
    }
  };

  return (
    <div style={{ border: '1px solid var(--border)', borderRadius: 6, padding: 6, display: 'flex', flexDirection: 'column', gap: 4 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span className="pill">{isItem ? (uiLang === 'zh' ? '物品' : 'Item') : (uiLang === 'zh' ? '流体' : 'Fluid')}</span>
        <div style={{ display: 'flex', gap: 4 }}>
          <button className="btn btn-sm" type="button" onClick={() => setCompOpen((v) => !v)}>
            {uiLang === 'zh' ? '组件' : 'Components'}
          </button>
          <button className="btn btn-danger btn-sm" type="button" onClick={onRemove}>
            <Trash2 size={10} />
          </button>
        </div>
      </div>

      <div className="field-row">
        <div className="field" style={{ marginBottom: 0 }}>
          <label>{t(uiLang, 'matchMode')}</label>
          <select
            value={isTag ? 'tag' : 'exact'}
            onChange={(e) => {
              const useTag = e.target.value === 'tag';
              if (isItem) {
                onChange({
                  ...entry,
                  item: useTag ? undefined : entry.item ?? 'minecraft:oak_log',
                  tag: useTag ? entry.tag ?? 'minecraft:logs' : undefined,
                });
              } else {
                onChange({
                  ...entry,
                  fluid: useTag ? undefined : entry.fluid ?? 'minecraft:water',
                  fluid_tag: useTag ? entry.fluid_tag ?? 'minecraft:water' : undefined,
                });
              }
            }}
          >
            <option value="exact">{isItem ? t(uiLang, 'exactItem') : (uiLang === 'zh' ? '指定流体' : 'Exact Fluid')}</option>
            <option value="tag">{isItem ? t(uiLang, 'itemTag') : (uiLang === 'zh' ? '流体标签' : 'Fluid Tag')}</option>
          </select>
        </div>
        <div className="field" style={{ marginBottom: 0 }}>
          <label>{isItem ? t(uiLang, 'count') : t(uiLang, 'amountMb')}</label>
          <input
            type="number"
            min={1}
            value={entry.count ?? (isItem ? 1 : 1000)}
            onChange={(e) => onChange({ ...entry, count: Math.max(1, Number(e.target.value) || 1) })}
          />
        </div>
      </div>

      <div className="field" style={{ marginBottom: 0 }}>
        <RegistryPickerButton
          uiLang={uiLang}
          kind={isItem ? (isTag ? 'item_tag' : 'item') : (isTag ? 'fluid_tag' : 'fluid')}
          value={isItem ? (isTag ? entry.tag ?? '' : entry.item ?? '') : (isTag ? entry.fluid_tag ?? '' : entry.fluid ?? '')}
          components={entry.components}
          placeholder={t(uiLang, 'searchRegistry')}
          onChange={(val, components) => {
            if (isItem) {
              const nextComponents =
                !isTag && components && Object.keys(components).length > 0 ? components : undefined;
              onChange({
                ...entry,
                item: isTag ? undefined : val,
                tag: isTag ? val : undefined,
                components: isTag ? entry.components : nextComponents,
              });
            } else {
              onChange({ ...entry, fluid: isTag ? undefined : val, fluid_tag: isTag ? val : undefined });
            }
          }}
        />
      </div>

      {compOpen && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 4, marginTop: 2 }}>
          <div className="field" style={{ marginBottom: 0 }}>
            <label>{uiLang === 'zh' ? '组件匹配策略' : 'Component Match'}</label>
            <select
              value={entry.match_components ?? 'fuzzy'}
              onChange={(e) => onChange({ ...entry, match_components: e.target.value as MatchComponentsMode })}
            >
              <option value="fuzzy">fuzzy</option>
              <option value="strict">strict</option>
              <option value="ignore">ignore</option>
            </select>
          </div>
          <div className="field" style={{ marginBottom: 0 }}>
            <label>{uiLang === 'zh' ? 'DataComponentPatch (JSON)' : 'DataComponentPatch (JSON)'}</label>
            <textarea
              rows={2}
              style={{ fontFamily: 'ui-monospace, monospace', fontSize: 11 }}
              placeholder='{"minecraft:damage": 0}'
              value={compText}
              onChange={(e) => handleCompChange(e.target.value)}
            />
            {compErr && <span style={{ color: '#fca5a5', fontSize: 11 }}>{compErr}</span>}
          </div>
        </div>
      )}
    </div>
  );
}

function DimensionGroupFields({
  uiLang,
  group,
  onChange,
}: {
  uiLang: UiLang;
  group: DimensionTaskGroup;
  onChange: (g: DimensionTaskGroup) => void;
}) {
  return (
    <div className="field" style={{ marginBottom: 2 }}>
      <label>{uiLang === 'zh' ? '目标维度 ID' : 'Target Dimension ID'}</label>
      <input
        list="et-quest-dimensions"
        value={group.dimension}
        placeholder="minecraft:the_nether"
        onChange={(e) => onChange({ ...group, dimension: e.target.value })}
      />
      <datalist id="et-quest-dimensions">
        <option value="minecraft:overworld" />
        <option value="minecraft:the_nether" />
        <option value="minecraft:the_end" />
      </datalist>
    </div>
  );
}

function BiomeGroupFields({
  uiLang,
  group,
  onChange,
}: {
  uiLang: UiLang;
  group: BiomeTaskGroup;
  onChange: (g: BiomeTaskGroup) => void;
}) {
  const isTag = !!group.biome_tag && !group.biome;
  return (
    <div className="field-row">
      <div className="field" style={{ marginBottom: 0 }}>
        <label>{uiLang === 'zh' ? '匹配方式' : 'Target Type'}</label>
        <select
          value={isTag ? 'tag' : 'biome'}
          onChange={(e) => {
            const useTag = e.target.value === 'tag';
            onChange({
              ...group,
              biome: useTag ? undefined : group.biome ?? 'minecraft:plains',
              biome_tag: useTag ? group.biome_tag ?? 'minecraft:is_overworld' : undefined,
            });
          }}
        >
          <option value="biome">{uiLang === 'zh' ? '指定群系' : 'Biome ID'}</option>
          <option value="tag">{uiLang === 'zh' ? '群系标签' : 'Biome Tag'}</option>
        </select>
      </div>
      <div className="field" style={{ marginBottom: 0 }}>
        <label>{isTag ? (uiLang === 'zh' ? '群系 Tag' : 'Biome Tag') : (uiLang === 'zh' ? '群系 ID' : 'Biome ID')}</label>
        <input
          value={isTag ? group.biome_tag ?? '' : group.biome ?? ''}
          placeholder={isTag ? 'minecraft:is_forest' : 'minecraft:desert'}
          onChange={(e) =>
            onChange({
              ...group,
              biome: isTag ? undefined : e.target.value,
              biome_tag: isTag ? e.target.value : undefined,
            })
          }
        />
      </div>
    </div>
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
  const [compText, setCompText] = useState(() =>
    reward.item.components && Object.keys(reward.item.components).length > 0
      ? JSON.stringify(reward.item.components, null, 2)
      : ''
  );
  const [compErr, setCompErr] = useState('');

  const rewardCompJson =
    reward.item.components && Object.keys(reward.item.components).length > 0
      ? JSON.stringify(reward.item.components, null, 2)
      : '';

  useEffect(() => {
    setCompText(rewardCompJson);
    setCompErr('');
  }, [rewardCompJson]);

  const handleCompChange = (raw: string) => {
    setCompText(raw);
    if (!raw.trim()) {
      setCompErr('');
      onChange({ ...reward, item: { ...reward.item, components: undefined } });
      return;
    }
    try {
      const parsed = JSON.parse(raw);
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        setCompErr('');
        onChange({ ...reward, item: { ...reward.item, components: parsed } });
      } else {
        setCompErr(uiLang === 'zh' ? '必须是 JSON 对象' : 'Must be a JSON object');
      }
    } catch {
      setCompErr(uiLang === 'zh' ? 'JSON 语法错误' : 'Invalid JSON');
    }
  };

  return (
    <>
      <div className="field">
        <label>{t(uiLang, 'itemId')}</label>
        <RegistryPickerButton
          uiLang={uiLang}
          kind="item"
          value={reward.item.id}
          components={reward.item.components}
          placeholder={t(uiLang, 'searchRegistry')}
          onChange={(id, components) =>
            onChange({
              ...reward,
              item: {
                ...reward.item,
                id,
                components: components && Object.keys(components).length > 0 ? components : undefined,
              },
            })
          }
        />
      </div>
      <div className="field-row">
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
        <div className="field">
          <label>{uiLang === 'zh' ? '随机额外数量' : 'Random Bonus'}</label>
          <input
            type="number"
            min={0}
            value={reward.random_bonus ?? 0}
            onChange={(e) => onChange({ ...reward, random_bonus: Math.max(0, Number(e.target.value) || 0) })}
          />
        </div>
      </div>
      <div className="field">
        <label>{uiLang === 'zh' ? '组件 DataComponentPatch (JSON, 可选)' : 'Components (JSON, optional)'}</label>
        <textarea
          rows={2}
          style={{ fontFamily: 'ui-monospace, monospace', fontSize: 11 }}
          placeholder='{"minecraft:custom_name": "..."}'
          value={compText}
          onChange={(e) => handleCompChange(e.target.value)}
        />
        {compErr && <span style={{ color: '#fca5a5', fontSize: 11 }}>{compErr}</span>}
      </div>
    </>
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
      <label>{uiLang === 'zh' ? '奖励池 ID' : 'Reward Table ID'}</label>
      <select value={reward.table_id} onChange={(e) => onChange({ ...reward, table_id: e.target.value })}>
        {tableIds.map((id) => (
          <option key={id} value={id}>
            {id}
          </option>
        ))}
        {!tableIds.includes(reward.table_id) && <option value={reward.table_id}>{reward.table_id}</option>}
      </select>
    </div>
  );
}
