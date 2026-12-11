import { useState } from 'react';
import { ArrowDown, ArrowUp, Plus, Save, Trash2, X } from 'lucide-react';
import type { UiLang } from '../i18n';
import type { ChapterGroup, ChapterSummary } from '../types';

export interface ChapterOrderUpdate {
  id: string;
  group: string;
  order_index: number;
}

interface Props {
  uiLang: UiLang;
  packLocale: 'zh_cn' | 'en_us';
  groups: ChapterGroup[];
  chapters: ChapterSummary[];
  zhCn: Record<string, string>;
  enUs: Record<string, string>;
  resolveText: (raw?: string) => string;
  onSave: (
    nextGroups: ChapterGroup[],
    nextZh: Record<string, string>,
    nextEn: Record<string, string>,
    chapterUpdates: ChapterOrderUpdate[]
  ) => Promise<void>;
  onClose: () => void;
}

const ID_REGEX = /^[a-z0-9_.-]+$/;

export function ChapterGroupsModal({
  uiLang,
  packLocale,
  groups,
  chapters,
  zhCn,
  enUs,
  resolveText,
  onSave,
  onClose,
}: Props) {
  const [list, setList] = useState<ChapterGroup[]>(() =>
    [...groups].sort((a, b) => (a.order_index ?? 0) - (b.order_index ?? 0))
  );
  const [chapterList, setChapterList] = useState<ChapterSummary[]>(() =>
    [...chapters].sort((a, b) => (a.order_index ?? 0) - (b.order_index ?? 0))
  );
  const [zh, setZh] = useState<Record<string, string>>({ ...zhCn });
  const [en, setEn] = useState<Record<string, string>>({ ...enUs });
  const [newId, setNewId] = useState('');
  const [newTitle, setNewTitle] = useState('');
  const [saving, setSaving] = useState(false);

  const activeMap = packLocale === 'zh_cn' ? zh : en;
  const setActiveEntry = (key: string, val: string) => {
    if (packLocale === 'zh_cn') {
      setZh((prev) => ({ ...prev, [key]: val }));
    } else {
      setEn((prev) => ({ ...prev, [key]: val }));
    }
  };

  const validGroupIds = new Set(list.map((g) => g.id));

  const cleanNewId = newId.trim().toLowerCase();
  let newIdError = '';
  if (cleanNewId) {
    if (!ID_REGEX.test(cleanNewId)) {
      newIdError = uiLang === 'zh' ? '仅允许小写字母、数字、_、-、.' : 'Invalid group ID';
    } else if (list.some((g) => g.id === cleanNewId)) {
      newIdError = uiLang === 'zh' ? '该章节组 ID 已存在' : 'Group ID already exists';
    }
  }

  const handleAddGroup = (e: React.FormEvent) => {
    e.preventDefault();
    if (!cleanNewId || newIdError) return;
    const key = `et_quest.group.${cleanNewId}.title`;
    setActiveEntry(key, newTitle.trim() || cleanNewId);
    setList((prev) => [...prev, { id: cleanNewId, title: `@${key}`, order_index: prev.length }]);
    setNewId('');
    setNewTitle('');
  };

  const moveGroup = (idx: number, delta: -1 | 1) => {
    const target = idx + delta;
    if (target < 0 || target >= list.length) return;
    setList((prev) => {
      const copy = [...prev];
      const [item] = copy.splice(idx, 1);
      copy.splice(target, 0, item);
      return copy.map((g, i) => ({ ...g, order_index: i }));
    });
  };

  const removeGroup = (idx: number) => {
    const removedId = list[idx]?.id;
    setList((prev) => prev.filter((_, i) => i !== idx).map((g, i) => ({ ...g, order_index: i })));
    if (removedId) {
      // Move chapters from deleted group to ungrouped ("")
      setChapterList((prev) => prev.map((c) => (c.group === removedId ? { ...c, group: '' } : c)));
    }
  };

  const moveChapterInBucket = (bucketGroup: string | null, chapterId: string, delta: -1 | 1) => {
    const bucket = chapterList.filter((c) =>
      bucketGroup === null ? !c.group || !validGroupIds.has(c.group) : c.group === bucketGroup
    );
    const idx = bucket.findIndex((c) => c.id === chapterId);
    const target = idx + delta;
    if (idx < 0 || target < 0 || target >= bucket.length) return;

    const reordered = [...bucket];
    const [moved] = reordered.splice(idx, 1);
    reordered.splice(target, 0, moved);

    const newOrderMap = new Map<string, number>();
    reordered.forEach((c, i) => newOrderMap.set(c.id, i));

    setChapterList((prev) =>
      prev
        .map((c) => (newOrderMap.has(c.id) ? { ...c, order_index: newOrderMap.get(c.id)! } : c))
        .sort((a, b) => (a.order_index ?? 0) - (b.order_index ?? 0))
    );
  };

  const reassignChapterGroup = (chapterId: string, nextGroup: string) => {
    const targetCount = chapterList.filter((c) =>
      nextGroup === '' ? !c.group || !validGroupIds.has(c.group) : c.group === nextGroup
    ).length;
    setChapterList((prev) =>
      prev.map((c) => (c.id === chapterId ? { ...c, group: nextGroup, order_index: targetCount } : c))
    );
  };

  const handleSave = async () => {
    setSaving(true);
    try {
      const normalizedGroups = list.map((g, i) => ({ ...g, order_index: i }));
      const origById = new Map(chapters.map((c) => [c.id, c]));
      const updates: ChapterOrderUpdate[] = [];
      for (const ch of chapterList) {
        const normalizedGroup = ch.group && validGroupIds.has(ch.group) ? ch.group : '';
        const orig = origById.get(ch.id);
        if (!orig || orig.group !== normalizedGroup || orig.order_index !== ch.order_index) {
          updates.push({ id: ch.id, group: normalizedGroup, order_index: ch.order_index });
        }
      }
      await onSave(normalizedGroups, zh, en, updates);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  const orphanedChapters = chapterList.filter((c) => !c.group || !validGroupIds.has(c.group));

  const renderChapterBucket = (bucketGroup: string | null, items: ChapterSummary[]) => {
    if (items.length === 0) {
      return (
        <div style={{ fontSize: 11, color: 'var(--muted)', padding: '2px 4px' }}>
          {uiLang === 'zh' ? '暂无章节' : 'No chapters'}
        </div>
      );
    }
    return (
      <div style={{ display: 'flex', flexDirection: 'column', gap: 4, marginTop: 4 }}>
        {items.map((ch, idx) => (
          <div
            key={ch.id}
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 6,
              background: '#181c24',
              border: '1px solid #2e3442',
              borderRadius: 5,
              padding: '4px 6px',
            }}
          >
            <span style={{ flex: 1, fontSize: 12, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
              {resolveText(ch.title) || ch.id}{' '}
              <span style={{ fontSize: 10, color: 'var(--muted)' }}>({ch.id})</span>
            </span>
            <select
              style={{ width: 125, padding: '3px 6px', fontSize: 11 }}
              value={ch.group && validGroupIds.has(ch.group) ? ch.group : ''}
              onChange={(e) => reassignChapterGroup(ch.id, e.target.value)}
            >
              <option value="">{uiLang === 'zh' ? '(孤立/未分组)' : '(Ungrouped)'}</option>
              {list.map((g) => (
                <option key={g.id} value={g.id}>
                  {g.id}
                </option>
              ))}
            </select>
            <button
              className="btn btn-sm"
              onClick={() => moveChapterInBucket(bucketGroup, ch.id, -1)}
              disabled={idx === 0}
            >
              <ArrowUp size={11} />
            </button>
            <button
              className="btn btn-sm"
              onClick={() => moveChapterInBucket(bucketGroup, ch.id, 1)}
              disabled={idx === items.length - 1}
            >
              <ArrowDown size={11} />
            </button>
          </div>
        ))}
      </div>
    );
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-panel" style={{ width: 'min(660px, 95vw)' }} onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <strong>
            {uiLang === 'zh' ? '章节组与章节排序管理' : 'Chapter Groups & Ordering'}{' '}
            <span className="pill">{packLocale}</span>
          </strong>
          <button className="btn btn-sm" onClick={onClose}>
            <X size={13} />
          </button>
        </div>

        <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {/* Inline create form: ID + Title together */}
          <form className="card" onSubmit={handleAddGroup}>
            <div className="card-header">
              <span>{uiLang === 'zh' ? '新增章节组' : 'Add Chapter Group'}</span>
              {cleanNewId && !newIdError && (
                <code style={{ fontSize: 10, color: 'var(--muted)' }}>@et_quest.group.{cleanNewId}.title</code>
              )}
            </div>
            <div style={{ display: 'flex', gap: 8, alignItems: 'flex-end' }}>
              <div className="field" style={{ flex: 1, marginBottom: 0 }}>
                <label>{uiLang === 'zh' ? '章节组 ID' : 'Group ID'}</label>
                <input value={newId} placeholder="era_steam" onChange={(e) => setNewId(e.target.value)} />
              </div>
              <div className="field" style={{ flex: 1, marginBottom: 0 }}>
                <label>
                  {uiLang === 'zh' ? '标题' : 'Title'} ({packLocale})
                </label>
                <input
                  value={newTitle}
                  placeholder={packLocale === 'zh_cn' ? '例如：蒸汽时代' : 'e.g. Steam Era'}
                  onChange={(e) => setNewTitle(e.target.value)}
                />
              </div>
              <button type="submit" className="btn btn-primary" disabled={!cleanNewId || !!newIdError}>
                <Plus size={13} /> {uiLang === 'zh' ? '添加' : 'Add'}
              </button>
            </div>
            {newIdError && <span style={{ color: '#fca5a5', fontSize: 11 }}>{newIdError}</span>}
          </form>

          {/* Existing groups + their ordered chapters */}
          {list.map((group, idx) => {
            const langKey = group.title?.startsWith('@')
              ? group.title.slice(1)
              : `et_quest.group.${group.id}.title`;
            const isDerived = group.title?.startsWith('@');
            const groupChapters = chapterList.filter((c) => c.group === group.id);
            return (
              <div key={group.id} className="card">
                <div className="card-header">
                  <span style={{ fontFamily: 'ui-monospace, monospace' }}>{group.id}</span>
                  <div style={{ display: 'flex', gap: 4 }}>
                    <button className="btn btn-sm" onClick={() => moveGroup(idx, -1)} disabled={idx === 0}>
                      <ArrowUp size={11} />
                    </button>
                    <button className="btn btn-sm" onClick={() => moveGroup(idx, 1)} disabled={idx === list.length - 1}>
                      <ArrowDown size={11} />
                    </button>
                    <button className="btn btn-danger btn-sm" onClick={() => removeGroup(idx)}>
                      <Trash2 size={11} />
                    </button>
                  </div>
                </div>

                <div className="field" style={{ marginBottom: 0 }}>
                  <label>
                    {uiLang === 'zh' ? '组名称' : 'Title'} ({packLocale}) · <code>@{langKey}</code>
                  </label>
                  <input
                    value={isDerived ? activeMap[langKey] ?? '' : group.title ?? ''}
                    onChange={(e) => {
                      const val = e.target.value;
                      if (!isDerived) {
                        setList((prev) =>
                          prev.map((g, i) => (i === idx ? { ...g, title: `@${langKey}` } : g))
                        );
                      }
                      setActiveEntry(langKey, val);
                    }}
                  />
                </div>

                {renderChapterBucket(group.id, groupChapters)}
              </div>
            );
          })}

          {/* Explicit Orphaned / Ungrouped Chapters Section */}
          <div className="card" style={{ borderStyle: 'dashed', borderColor: '#525b70' }}>
            <div className="card-header">
              <span>
                {uiLang === 'zh'
                  ? `孤立 / 未分组章节 (${orphanedChapters.length})`
                  : `Orphaned / Ungrouped Chapters (${orphanedChapters.length})`}
              </span>
            </div>
            {renderChapterBucket(null, orphanedChapters)}
          </div>
        </div>

        <div className="modal-footer">
          <span style={{ fontSize: 11, color: 'var(--muted)' }}>
            {uiLang === 'zh'
              ? '可直接调整组顺序、组内章节顺序及归属分组'
              : 'Reorder groups, chapters, and reassign orphaned chapters here'}
          </span>
          <div style={{ display: 'flex', gap: 6 }}>
            <button className="btn" onClick={onClose}>
              {uiLang === 'zh' ? '取消' : 'Cancel'}
            </button>
            <button className="btn btn-primary" onClick={handleSave} disabled={saving}>
              <Save size={13} /> {uiLang === 'zh' ? '保存并热重载' : 'Save & Reload'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
