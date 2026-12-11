import { useState } from 'react';
import { ArrowDown, ArrowUp, Plus, Save, Trash2, X } from 'lucide-react';
import type { UiLang } from '../i18n';
import type { ChapterGroup } from '../types';

interface Props {
  uiLang: UiLang;
  packLocale: 'zh_cn' | 'en_us';
  groups: ChapterGroup[];
  zhCn: Record<string, string>;
  enUs: Record<string, string>;
  onSave: (
    nextGroups: ChapterGroup[],
    nextZh: Record<string, string>,
    nextEn: Record<string, string>
  ) => Promise<void>;
  onClose: () => void;
}

const ID_REGEX = /^[a-z0-9_.-]+$/;

export function ChapterGroupsModal({ uiLang, packLocale, groups, zhCn, enUs, onSave, onClose }: Props) {
  const [list, setList] = useState<ChapterGroup[]>(() =>
    [...groups].sort((a, b) => (a.order_index ?? 0) - (b.order_index ?? 0))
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

  const move = (idx: number, delta: -1 | 1) => {
    const target = idx + delta;
    if (target < 0 || target >= list.length) return;
    setList((prev) => {
      const copy = [...prev];
      const [item] = copy.splice(idx, 1);
      copy.splice(target, 0, item);
      return copy.map((g, i) => ({ ...g, order_index: i }));
    });
  };

  const remove = (idx: number) => {
    setList((prev) => prev.filter((_, i) => i !== idx).map((g, i) => ({ ...g, order_index: i })));
  };

  const handleSave = async () => {
    setSaving(true);
    try {
      const normalized = list.map((g, i) => ({ ...g, order_index: i }));
      await onSave(normalized, zh, en);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-panel" style={{ width: 'min(580px, 94vw)' }} onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <strong>
            {uiLang === 'zh' ? '章节组管理' : 'Chapter Groups'} <span className="pill">{packLocale}</span>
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
                <input
                  value={newId}
                  placeholder="era_steam"
                  onChange={(e) => setNewId(e.target.value)}
                />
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

          {list.length === 0 && (
            <div style={{ color: 'var(--muted)', padding: 12, textAlign: 'center' }}>
              {uiLang === 'zh' ? '暂无章节组' : 'No chapter groups yet.'}
            </div>
          )}

          {list.map((group, idx) => {
            const langKey = group.title?.startsWith('@')
              ? group.title.slice(1)
              : `et_quest.group.${group.id}.title`;
            const isDerived = group.title?.startsWith('@');
            return (
              <div key={group.id} className="card">
                <div className="card-header">
                  <span style={{ fontFamily: 'ui-monospace, monospace' }}>{group.id}</span>
                  <div style={{ display: 'flex', gap: 4 }}>
                    <button className="btn btn-sm" onClick={() => move(idx, -1)} disabled={idx === 0}>
                      <ArrowUp size={11} />
                    </button>
                    <button className="btn btn-sm" onClick={() => move(idx, 1)} disabled={idx === list.length - 1}>
                      <ArrowDown size={11} />
                    </button>
                    <button className="btn btn-danger btn-sm" onClick={() => remove(idx)}>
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
              </div>
            );
          })}
        </div>

        <div className="modal-footer">
          <span />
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
