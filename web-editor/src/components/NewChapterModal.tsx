import { useEffect, useRef, useState } from 'react';
import { Plus, X } from 'lucide-react';
import type { UiLang } from '../i18n';
import type { ChapterGroup } from '../types';
import { QUEST_SHAPES } from './QuestNode';
import { RegistryPickerButton } from './RegistryBrowserModal';

interface Props {
  uiLang: UiLang;
  packLocale: 'zh_cn' | 'en_us';
  groups: ChapterGroup[];
  initialGroupId?: string;
  existingIds: Set<string>;
  onCreate: (
    id: string,
    title: string,
    groupId: string,
    iconItem: string,
    defaultShape: string,
    iconComponents?: Record<string, unknown>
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

export function NewChapterModal({
  uiLang,
  packLocale,
  groups,
  initialGroupId,
  existingIds,
  onCreate,
  onClose,
}: Props) {
  const [id, setId] = useState(() => generateShortId(existingIds));
  const [title, setTitle] = useState('');
  const [groupId, setGroupId] = useState(initialGroupId !== undefined ? initialGroupId : (groups[0]?.id ?? ''));
  const [iconItem, setIconItem] = useState('minecraft:book');
  const [iconComponents, setIconComponents] = useState<Record<string, unknown> | undefined>(undefined);
  const [defaultShape, setDefaultShape] = useState('');
  const [saving, setSaving] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  const cleanId = id.trim().toLowerCase();
  let error = '';
  if (!cleanId) {
    error = uiLang === 'zh' ? '请输入章节 ID' : 'Chapter ID is required';
  } else if (!ID_REGEX.test(cleanId)) {
    error = uiLang === 'zh' ? '仅允许小写字母、数字、_、-、.' : 'Only a-z, 0-9, _, -, . allowed';
  } else if (existingIds.has(cleanId)) {
    error = uiLang === 'zh' ? '该章节 ID 已存在' : 'Chapter ID already exists';
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (error || !cleanId) return;
    setSaving(true);
    try {
      await onCreate(cleanId, title.trim() || cleanId, groupId, iconItem, defaultShape, iconComponents);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form
        className="modal-panel"
        style={{ width: 'min(480px, 92vw)' }}
        onClick={(e) => e.stopPropagation()}
        onSubmit={handleSubmit}
      >
        <div className="modal-header">
          <strong>
            {uiLang === 'zh' ? '新建章节' : 'Create Chapter'} <span className="pill">{packLocale}</span>
          </strong>
          <button type="button" className="btn btn-sm" onClick={onClose}>
            <X size={13} />
          </button>
        </div>

        <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div className="field-row">
            <div className="field" style={{ marginBottom: 0 }}>
              <label>{uiLang === 'zh' ? '章节 ID（必填）' : 'Chapter ID (required)'}</label>
              <input
                ref={inputRef}
                value={id}
                placeholder="02_steam_age"
                onChange={(e) => setId(e.target.value)}
              />
              {error && cleanId && <span style={{ color: '#fca5a5', fontSize: 11 }}>{error}</span>}
            </div>
            <div className="field" style={{ marginBottom: 0 }}>
              <label>
                {uiLang === 'zh' ? '章节标题' : 'Chapter Title'} ({packLocale})
              </label>
              <input
                value={title}
                placeholder={packLocale === 'zh_cn' ? '例如：蒸汽时代' : 'e.g. Steam Age'}
                onChange={(e) => setTitle(e.target.value)}
              />
            </div>
          </div>

          <div className="field-row">
            <div className="field" style={{ marginBottom: 0 }}>
              <label>{uiLang === 'zh' ? '章节图标' : 'Chapter Icon'}</label>
              <RegistryPickerButton
                uiLang={uiLang}
                kind="item"
                value={iconItem}
                onChange={(val, components) => {
                  setIconItem(val || 'minecraft:book');
                  setIconComponents(val && components && Object.keys(components).length > 0 ? components : undefined);
                }}
              />
            </div>
            <div className="field" style={{ marginBottom: 0 }}>
              <label>{uiLang === 'zh' ? '所属章节组' : 'Chapter Group'}</label>
              <select value={groupId} onChange={(e) => setGroupId(e.target.value)}>
                <option value="">{uiLang === 'zh' ? '(未分组)' : '(Ungrouped)'}</option>
                {groups.map((g) => (
                  <option key={g.id} value={g.id}>
                    {g.id}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="field" style={{ marginBottom: 0 }}>
            <label>{uiLang === 'zh' ? '默认节点形状' : 'Default Quest Shape'}</label>
            <select value={defaultShape} onChange={(e) => setDefaultShape(e.target.value)}>
              <option value="">{uiLang === 'zh' ? '(继承全局默认)' : '(Pack Default)'}</option>
              {QUEST_SHAPES.map((sh) => (
                <option key={sh} value={sh}>
                  {sh}
                </option>
              ))}
            </select>
          </div>

          {cleanId && !error && (
            <div className="card" style={{ fontSize: 11, color: 'var(--muted)', gap: 3 }}>
              <div>{uiLang === 'zh' ? '自动派生的翻译键：' : 'Auto-derived translation key:'}</div>
              <code>@et_quest.chapter.{cleanId}.title</code>
            </div>
          )}
        </div>

        <div className="modal-footer">
          <span />
          <div style={{ display: 'flex', gap: 6 }}>
            <button type="button" className="btn" onClick={onClose}>
              {uiLang === 'zh' ? '取消' : 'Cancel'}
            </button>
            <button type="submit" className="btn btn-primary" disabled={!!error || saving}>
              <Plus size={13} /> {uiLang === 'zh' ? '创建章节' : 'Create Chapter'}
            </button>
          </div>
        </div>
      </form>
    </div>
  );
}
