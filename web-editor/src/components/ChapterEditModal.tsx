import { useState } from 'react';
import { Save, Trash2, X } from 'lucide-react';
import type { UiLang } from '../i18n';
import type { Chapter, ChapterGroup } from '../types';
import { QUEST_SHAPES } from './QuestNode';
import { RegistryPickerButton } from './RegistryBrowserModal';

interface Props {
  uiLang: UiLang;
  packLocale: 'zh_cn' | 'en_us';
  chapter: Chapter;
  groups: ChapterGroup[];
  zhCn: Record<string, string>;
  enUs: Record<string, string>;
  onSave: (
    updated: Chapter,
    nextZh: Record<string, string>,
    nextEn: Record<string, string>
  ) => Promise<void>;
  onDelete: (chapterId: string) => Promise<void>;
  onClose: () => void;
}

export function ChapterEditModal({
  uiLang,
  packLocale,
  chapter,
  groups,
  zhCn,
  enUs,
  onSave,
  onDelete,
  onClose,
}: Props) {
  const [draft, setDraft] = useState<Chapter>({ ...chapter });
  const [zh, setZh] = useState<Record<string, string>>({ ...zhCn });
  const [en, setEn] = useState<Record<string, string>>({ ...enUs });
  const [saving, setSaving] = useState(false);

  const isDerived = draft.title?.startsWith('@');
  const titleKey = isDerived ? draft.title!.slice(1) : `et_quest.chapter.${draft.id}.title`;
  const activeMap = packLocale === 'zh_cn' ? zh : en;
  const setActiveEntry = (key: string, val: string) => {
    if (packLocale === 'zh_cn') {
      setZh((prev) => ({ ...prev, [key]: val }));
    } else {
      setEn((prev) => ({ ...prev, [key]: val }));
    }
  };

  const handleSave = async () => {
    setSaving(true);
    try {
      await onSave(draft, zh, en);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    const ok = window.confirm(
      uiLang === 'zh'
        ? `确定要删除整个章节 "${chapter.id}"（含 ${chapter.quests.length} 个任务）吗？此操作不可撤销。`
        : `Delete chapter "${chapter.id}" (${chapter.quests.length} quests)? This cannot be undone.`
    );
    if (!ok) return;
    setSaving(true);
    try {
      await onDelete(chapter.id);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-panel" style={{ width: 'min(520px, 94vw)' }} onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <strong>
            {uiLang === 'zh' ? '编辑章节属性' : 'Edit Chapter'}: <code>{chapter.id}</code>{' '}
            <span className="pill">{packLocale}</span>
          </strong>
          <button className="btn btn-sm" onClick={onClose}>
            <X size={13} />
          </button>
        </div>

        <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div className="field-row">
            <div className="field" style={{ marginBottom: 0 }}>
              <label>{uiLang === 'zh' ? '所属章节组' : 'Chapter Group'}</label>
              <select
                value={draft.group ?? ''}
                onChange={(e) => setDraft({ ...draft, group: e.target.value })}
              >
                <option value="">{uiLang === 'zh' ? '(未分组)' : '(Ungrouped)'}</option>
                {groups.map((g) => (
                  <option key={g.id} value={g.id}>
                    {g.id}
                  </option>
                ))}
              </select>
            </div>
            <div className="field" style={{ marginBottom: 0 }}>
              <label>{uiLang === 'zh' ? '排序索引 (order_index)' : 'Order Index'}</label>
              <input
                type="number"
                value={draft.order_index ?? 0}
                onChange={(e) => setDraft({ ...draft, order_index: Number(e.target.value) || 0 })}
              />
            </div>
          </div>

          <div className="field" style={{ marginBottom: 0 }}>
            <label>
              {uiLang === 'zh' ? '章节标题' : 'Chapter Title'} ({packLocale}) · <code>@{titleKey}</code>
            </label>
            <input
              value={isDerived ? activeMap[titleKey] ?? '' : draft.title ?? ''}
              onChange={(e) => {
                const val = e.target.value;
                if (!isDerived) {
                  setDraft({ ...draft, title: `@${titleKey}` });
                }
                setActiveEntry(titleKey, val);
              }}
            />
          </div>

          <div className="field-row">
            <div className="field" style={{ marginBottom: 0 }}>
              <label>{uiLang === 'zh' ? '章节图标' : 'Chapter Icon'}</label>
              <RegistryPickerButton
                uiLang={uiLang}
                kind="item"
                value={draft.icon?.item ?? ''}
                components={draft.icon?.components}
                onChange={(item, components) =>
                  setDraft({
                    ...draft,
                    icon: item
                      ? {
                          ...draft.icon,
                          item,
                          components: components && Object.keys(components).length > 0 ? components : undefined,
                        }
                      : undefined,
                  })
                }
              />
              {draft.icon?.components && Object.keys(draft.icon.components).length > 0 && (
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginTop: 4 }}>
                  <span className="pill" title={JSON.stringify(draft.icon.components, null, 2)}>
                    {uiLang === 'zh'
                      ? `已附带 ${Object.keys(draft.icon.components).length} 项数据组件`
                      : `${Object.keys(draft.icon.components).length} component(s)`}
                  </span>
                  <button
                    type="button"
                    className="btn btn-sm"
                    onClick={() => setDraft({ ...draft, icon: draft.icon ? { ...draft.icon, components: undefined } : undefined })}
                  >
                    {uiLang === 'zh' ? '清除' : 'Clear'}
                  </button>
                </div>
              )}
            </div>
            <div className="field" style={{ marginBottom: 0 }}>
              <label>{uiLang === 'zh' ? '默认节点形状' : 'Default Quest Shape'}</label>
              <select
                value={draft.default_quest_shape ?? ''}
                onChange={(e) => setDraft({ ...draft, default_quest_shape: e.target.value || undefined })}
              >
                <option value="">{uiLang === 'zh' ? '(继承全局默认)' : '(Pack Default)'}</option>
                {QUEST_SHAPES.map((sh) => (
                  <option key={sh} value={sh}>
                    {sh}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="checkbox-grid">
            <label className="checkbox-label">
              <input
                type="checkbox"
                checked={!!draft.default_hide_dependency_lines}
                onChange={(e) => setDraft({ ...draft, default_hide_dependency_lines: e.target.checked })}
              />
              {uiLang === 'zh' ? '默认隐藏依赖连线' : 'Hide dependency lines'}
            </label>
            <label className="checkbox-label">
              <input
                type="checkbox"
                checked={!!draft.always_invisible}
                onChange={(e) => setDraft({ ...draft, always_invisible: e.target.checked })}
              />
              {uiLang === 'zh' ? '始终隐藏章节' : 'Always invisible'}
            </label>
            <label className="checkbox-label">
              <input
                type="checkbox"
                checked={!!draft.auto_pin}
                onChange={(e) => setDraft({ ...draft, auto_pin: e.target.checked })}
              />
              {uiLang === 'zh' ? '自动置顶追踪' : 'Auto pin'}
            </label>
          </div>
        </div>

        <div className="modal-footer">
          <button className="btn btn-danger" onClick={handleDelete} disabled={saving}>
            <Trash2 size={13} /> {uiLang === 'zh' ? '删除章节' : 'Delete Chapter'}
          </button>
          <div style={{ display: 'flex', gap: 6 }}>
            <button className="btn" onClick={onClose}>
              {uiLang === 'zh' ? '取消' : 'Cancel'}
            </button>
            <button className="btn btn-primary" onClick={handleSave} disabled={saving}>
              <Save size={13} /> {uiLang === 'zh' ? '保存章节' : 'Save Chapter'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
