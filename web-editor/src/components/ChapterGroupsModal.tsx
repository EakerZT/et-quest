import { useState } from 'react';
import { ArrowDown, ArrowUp, Plus, Save, Trash2, X } from 'lucide-react';
import type { UiLang } from '../i18n';
import type { ChapterGroup, ChapterSummary } from '../types';

export interface ChapterOrderUpdate {
  id: string;
  group: string;
  order_index: number;
}

type TopLevelEntry = { kind: 'group'; id: string } | { kind: 'chapter'; id: string };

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

function generateShortId(existing: Set<string>): string {
  for (let i = 0; i < 32; i++) {
    const bytes = new Uint8Array(4);
    crypto.getRandomValues(bytes);
    const id = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
    if (!existing.has(id)) return id;
  }
  return Math.random().toString(16).slice(2, 10);
}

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
  const [groupMap, setGroupMap] = useState<Map<string, ChapterGroup>>(() => {
    const m = new Map<string, ChapterGroup>();
    for (const g of groups) m.set(g.id, { ...g });
    return m;
  });

  const [chapterList, setChapterList] = useState<ChapterSummary[]>(() =>
    [...chapters].sort((a, b) => (a.order_index ?? 0) - (b.order_index ?? 0))
  );

  // Unified top-level ordering interleaving chapter groups and top-level (ungrouped) chapters
  const [topOrder, setTopOrder] = useState<TopLevelEntry[]>(() => {
    const validIds = new Set(groups.map((g) => g.id));
    const items: Array<{ order: number; key: string; entry: TopLevelEntry }> = [];
    for (const g of groups) {
      items.push({ order: g.order_index ?? 0, key: `g:${g.id}`, entry: { kind: 'group', id: g.id } });
    }
    for (const c of chapters) {
      if (!c.group || !validIds.has(c.group)) {
        items.push({ order: c.order_index ?? 0, key: `c:${c.id}`, entry: { kind: 'chapter', id: c.id } });
      }
    }
    items.sort((a, b) => a.order - b.order || a.key.localeCompare(b.key));
    return items.map((x) => x.entry);
  });

  const [zh, setZh] = useState<Record<string, string>>({ ...zhCn });
  const [en, setEn] = useState<Record<string, string>>({ ...enUs });
  const [newId, setNewId] = useState(() => generateShortId(new Set(groups.map((g) => g.id))));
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

  const allGroups = topOrder
    .filter((e) => e.kind === 'group')
    .map((e) => groupMap.get(e.id)!)
    .filter(Boolean);
  const validGroupIds = new Set(groupMap.keys());

  const cleanNewId = newId.trim().toLowerCase();
  let newIdError = '';
  if (cleanNewId) {
    if (!ID_REGEX.test(cleanNewId)) {
      newIdError = uiLang === 'zh' ? '仅允许小写字母、数字、_、-、.' : 'Invalid group ID';
    } else if (groupMap.has(cleanNewId)) {
      newIdError = uiLang === 'zh' ? '该章节组 ID 已存在' : 'Group ID already exists';
    }
  }

  const handleAddGroup = (e: React.FormEvent) => {
    e.preventDefault();
    if (!cleanNewId || newIdError) return;
    const key = `et_quest.group.${cleanNewId}.title`;
    setActiveEntry(key, newTitle.trim() || cleanNewId);
    setGroupMap((prev) => {
      const next = new Map(prev);
      next.set(cleanNewId, { id: cleanNewId, title: `@${key}`, order_index: topOrder.length });
      return next;
    });
    setTopOrder((prev) => [...prev, { kind: 'group', id: cleanNewId }]);
    const nextExisting = new Set(groupMap.keys());
    nextExisting.add(cleanNewId);
    setNewId(generateShortId(nextExisting));
    setNewTitle('');
  };

  const moveTopEntry = (idx: number, delta: -1 | 1) => {
    const target = idx + delta;
    if (target < 0 || target >= topOrder.length) return;
    setTopOrder((prev) => {
      const copy = [...prev];
      const [item] = copy.splice(idx, 1);
      copy.splice(target, 0, item);
      return copy;
    });
  };

  const removeGroup = (groupId: string) => {
    const promoted = chapterList.filter((c) => c.group === groupId).map((c) => c.id);
    setGroupMap((prev) => {
      const next = new Map(prev);
      next.delete(groupId);
      return next;
    });
    setChapterList((prev) => prev.map((c) => (c.group === groupId ? { ...c, group: '' } : c)));
    setTopOrder((prev) => {
      const next: TopLevelEntry[] = [];
      for (const e of prev) {
        if (e.kind === 'group' && e.id === groupId) {
          for (const cid of promoted) next.push({ kind: 'chapter', id: cid });
        } else {
          next.push(e);
        }
      }
      return next;
    });
  };

  const moveChapterInGroup = (groupId: string, chapterId: string, delta: -1 | 1) => {
    const bucket = chapterList.filter((c) => c.group === groupId);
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
    const wasTopLevel = !chapterList.find((c) => c.id === chapterId)?.group
      || !validGroupIds.has(chapterList.find((c) => c.id === chapterId)!.group);

    if (nextGroup === '') {
      // Promote to top-level chapter
      setChapterList((prev) => prev.map((c) => (c.id === chapterId ? { ...c, group: '' } : c)));
      if (!wasTopLevel) {
        setTopOrder((prev) => [...prev, { kind: 'chapter', id: chapterId }]);
      }
    } else {
      // Assign into target group
      const targetCount = chapterList.filter((c) => c.group === nextGroup).length;
      setChapterList((prev) =>
        prev.map((c) => (c.id === chapterId ? { ...c, group: nextGroup, order_index: targetCount } : c))
      );
      if (wasTopLevel) {
        setTopOrder((prev) => prev.filter((e) => !(e.kind === 'chapter' && e.id === chapterId)));
      }
    }
  };

  const handleSave = async () => {
    setSaving(true);
    try {
      const normalizedGroups: ChapterGroup[] = [];
      const topChapterOrder = new Map<string, number>();

      topOrder.forEach((entry, idx) => {
        if (entry.kind === 'group') {
          const g = groupMap.get(entry.id);
          if (g) normalizedGroups.push({ ...g, order_index: idx });
        } else {
          topChapterOrder.set(entry.id, idx);
        }
      });

      const origById = new Map(chapters.map((c) => [c.id, c]));
      const updates: ChapterOrderUpdate[] = [];
      for (const ch of chapterList) {
        const normalizedGroup = ch.group && validGroupIds.has(ch.group) ? ch.group : '';
        const finalOrder =
          normalizedGroup === '' ? (topChapterOrder.get(ch.id) ?? ch.order_index) : ch.order_index;
        const orig = origById.get(ch.id);
        if (!orig || orig.group !== normalizedGroup || orig.order_index !== finalOrder) {
          updates.push({ id: ch.id, group: normalizedGroup, order_index: finalOrder });
        }
      }
      await onSave(normalizedGroups, zh, en, updates);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  const renderGroupChapters = (groupId: string, items: ChapterSummary[]) => {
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
              style={{ width: 130, padding: '3px 6px', fontSize: 11 }}
              value={groupId}
              onChange={(e) => reassignChapterGroup(ch.id, e.target.value)}
            >
              <option value="">{uiLang === 'zh' ? '(顶级 / 无分组)' : '(Top-Level)'}</option>
              {allGroups.map((g) => (
                <option key={g.id} value={g.id}>
                  {g.id}
                </option>
              ))}
            </select>
            <button
              className="btn btn-sm"
              onClick={() => moveChapterInGroup(groupId, ch.id, -1)}
              disabled={idx === 0}
            >
              <ArrowUp size={11} />
            </button>
            <button
              className="btn btn-sm"
              onClick={() => moveChapterInGroup(groupId, ch.id, 1)}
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
      <div className="modal-panel" style={{ width: 'min(680px, 95vw)' }} onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <strong>
            {uiLang === 'zh' ? '章节组与顶级章节排序管理' : 'Chapter Groups & Top-Level Ordering'}{' '}
            <span className="pill">{packLocale}</span>
          </strong>
          <button className="btn btn-sm" onClick={onClose}>
            <X size={13} />
          </button>
        </div>

        <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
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

          {/* Unified top-level list: chapter groups AND top-level (orphaned) chapters can be freely reordered together */}
          {topOrder.map((entry, idx) => {
            if (entry.kind === 'chapter') {
              const ch = chapterList.find((c) => c.id === entry.id);
              if (!ch) return null;
              return (
                <div
                  key={`c:${ch.id}`}
                  className="card"
                  style={{ borderStyle: 'dashed', borderColor: '#525b70', padding: '8px 10px' }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <span className="pill">{uiLang === 'zh' ? '顶级章节' : 'Top Chapter'}</span>
                    <span style={{ flex: 1, fontSize: 12, fontWeight: 500 }}>
                      {resolveText(ch.title) || ch.id}{' '}
                      <span style={{ fontSize: 10, color: 'var(--muted)' }}>({ch.id})</span>
                    </span>
                    <select
                      style={{ width: 130, padding: '3px 6px', fontSize: 11 }}
                      value=""
                      onChange={(e) => reassignChapterGroup(ch.id, e.target.value)}
                    >
                      <option value="">{uiLang === 'zh' ? '(顶级 / 无分组)' : '(Top-Level)'}</option>
                      {allGroups.map((g) => (
                        <option key={g.id} value={g.id}>
                          {g.id}
                        </option>
                      ))}
                    </select>
                    <button className="btn btn-sm" onClick={() => moveTopEntry(idx, -1)} disabled={idx === 0}>
                      <ArrowUp size={11} />
                    </button>
                    <button
                      className="btn btn-sm"
                      onClick={() => moveTopEntry(idx, 1)}
                      disabled={idx === topOrder.length - 1}
                    >
                      <ArrowDown size={11} />
                    </button>
                  </div>
                </div>
              );
            }

            const group = groupMap.get(entry.id);
            if (!group) return null;
            const langKey = group.title?.startsWith('@')
              ? group.title.slice(1)
              : `et_quest.group.${group.id}.title`;
            const isDerived = group.title?.startsWith('@');
            const groupChapters = chapterList.filter((c) => c.group === group.id);

            return (
              <div key={`g:${group.id}`} className="card">
                <div className="card-header">
                  <span>
                    <span className="pill" style={{ marginRight: 6 }}>
                      {uiLang === 'zh' ? '章节组' : 'Group'}
                    </span>
                    <span style={{ fontFamily: 'ui-monospace, monospace' }}>{group.id}</span>
                  </span>
                  <div style={{ display: 'flex', gap: 4 }}>
                    <button className="btn btn-sm" onClick={() => moveTopEntry(idx, -1)} disabled={idx === 0}>
                      <ArrowUp size={11} />
                    </button>
                    <button
                      className="btn btn-sm"
                      onClick={() => moveTopEntry(idx, 1)}
                      disabled={idx === topOrder.length - 1}
                    >
                      <ArrowDown size={11} />
                    </button>
                    <button className="btn btn-danger btn-sm" onClick={() => removeGroup(group.id)}>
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
                        setGroupMap((prev) => {
                          const next = new Map(prev);
                          next.set(group.id, { ...group, title: `@${langKey}` });
                          return next;
                        });
                      }
                      setActiveEntry(langKey, val);
                    }}
                  />
                </div>

                {renderGroupChapters(group.id, groupChapters)}
              </div>
            );
          })}
        </div>

        <div className="modal-footer">
          <span style={{ fontSize: 11, color: 'var(--muted)' }}>
            {uiLang === 'zh'
              ? '顶级章节与章节组可自由混排上下调整顺序'
              : 'Top-level chapters and chapter groups share a unified order'}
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
