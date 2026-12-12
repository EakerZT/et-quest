import { useEffect, useRef, useState } from 'react';
import { Plus, X } from 'lucide-react';
import type { UiLang } from '../i18n';
import { QUEST_SHAPES } from './QuestNode';
import { RegistryPickerButton } from './RegistryBrowserModal';

interface Props {
  uiLang: UiLang;
  packLocale: 'zh_cn' | 'en_us';
  chapterId: string;
  existingIds: Set<string>;
  onCreate: (
    fullId: string,
    localeTitle: string,
    iconItem: string,
    shape: string,
    iconComponents?: Record<string, unknown>
  ) => void;
  onClose: () => void;
}

const SHORT_ID_REGEX = /^[a-z0-9_.-]+$/;

function generateShortId(chapterId: string, existingFullIds: Set<string>): string {
  for (let i = 0; i < 32; i++) {
    const bytes = new Uint8Array(4);
    crypto.getRandomValues(bytes);
    const id = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
    if (!existingFullIds.has(`${chapterId}/${id}`)) return id;
  }
  return Math.random().toString(16).slice(2, 10);
}

export function NewQuestModal({ uiLang, packLocale, chapterId, existingIds, onCreate, onClose }: Props) {
  const [shortId, setShortId] = useState(() => generateShortId(chapterId, existingIds));
  const [title, setTitle] = useState('');
  const [iconItem, setIconItem] = useState('minecraft:book');
  const [iconComponents, setIconComponents] = useState<Record<string, unknown> | undefined>(undefined);
  const [shape, setShape] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  const trimmed = shortId.trim().toLowerCase();
  const fullId = trimmed ? `${chapterId}/${trimmed}` : '';
  const dotPrefix = fullId ? `et_quest.${fullId.replace(/\//g, '.')}` : '';

  let error = '';
  if (!trimmed) {
    error = uiLang === 'zh' ? '请输入任务 ID' : 'Quest ID is required';
  } else if (!SHORT_ID_REGEX.test(trimmed)) {
    error = uiLang === 'zh' ? '仅允许小写字母、数字、_、-、.' : 'Only a-z, 0-9, _, -, . allowed';
  } else if (existingIds.has(fullId)) {
    error = uiLang === 'zh' ? '该任务 ID 已存在' : 'Quest ID already exists';
  }

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (error || !fullId) return;
    onCreate(fullId, title.trim() || trimmed, iconItem, shape, iconComponents);
    onClose();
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
            {uiLang === 'zh' ? '新建任务节点' : 'Create New Quest'} <span className="pill">{packLocale}</span>
          </strong>
          <button type="button" className="btn btn-sm" onClick={onClose}>
            <X size={13} />
          </button>
        </div>

        <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div className="field" style={{ marginBottom: 0 }}>
            <label>{uiLang === 'zh' ? '任务短 ID（必填，自动带章节前缀）' : 'Short Quest ID (required)'}</label>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <span className="pill" style={{ padding: '5px 8px', fontSize: 11 }}>{chapterId}/</span>
              <input
                ref={inputRef}
                value={shortId}
                placeholder="craft_furnace"
                onChange={(e) => setShortId(e.target.value)}
              />
            </div>
            {error && trimmed && <span style={{ color: '#fca5a5', fontSize: 11 }}>{error}</span>}
          </div>

          <div className="field" style={{ marginBottom: 0 }}>
            <label>
              {uiLang === 'zh' ? '任务标题' : 'Quest Title'} ({packLocale})
            </label>
            <input
              value={title}
              placeholder={packLocale === 'zh_cn' ? '例如：制作熔炉' : 'e.g. Craft Furnace'}
              onChange={(e) => setTitle(e.target.value)}
            />
          </div>

          <div className="field-row">
            <div className="field" style={{ marginBottom: 0 }}>
              <label>{uiLang === 'zh' ? '节点图标' : 'Icon Item'}</label>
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
              <label>{uiLang === 'zh' ? '节点形状' : 'Shape'}</label>
              <select value={shape} onChange={(e) => setShape(e.target.value)}>
                <option value="">{uiLang === 'zh' ? '(继承章节默认)' : '(Chapter Default)'}</option>
                {QUEST_SHAPES.map((sh) => (
                  <option key={sh} value={sh}>
                    {sh}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {dotPrefix && !error && (
            <div className="card" style={{ fontSize: 11, color: 'var(--muted)', gap: 3 }}>
              <div>{uiLang === 'zh' ? '自动派生的翻译键：' : 'Auto-derived translation key:'}</div>
              <code>@{dotPrefix}.title</code>
            </div>
          )}
        </div>

        <div className="modal-footer">
          <span />
          <div style={{ display: 'flex', gap: 6 }}>
            <button type="button" className="btn" onClick={onClose}>
              {uiLang === 'zh' ? '取消' : 'Cancel'}
            </button>
            <button type="submit" className="btn btn-primary" disabled={!!error}>
              <Plus size={13} /> {uiLang === 'zh' ? '创建任务' : 'Create Quest'}
            </button>
          </div>
        </div>
      </form>
    </div>
  );
}
