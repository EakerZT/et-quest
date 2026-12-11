import { useState } from 'react';
import { Plus, Save, Trash2, X } from 'lucide-react';
import { t, type UiLang } from '../i18n';

interface Props {
  uiLang: UiLang;
  zhCn: Record<string, string>;
  enUs: Record<string, string>;
  onSave: (zhCn: Record<string, string>, enUs: Record<string, string>) => Promise<void>;
  onClose: () => void;
}

export function LangModal({ uiLang, zhCn, enUs, onSave, onClose }: Props) {
  const [zh, setZh] = useState<Record<string, string>>({ ...zhCn });
  const [en, setEn] = useState<Record<string, string>>({ ...enUs });
  const [filter, setFilter] = useState('');
  const [saving, setSaving] = useState(false);

  const allKeys = Array.from(new Set([...Object.keys(zh), ...Object.keys(en)])).sort();
  const q = filter.trim().toLowerCase();
  const visibleKeys = allKeys.filter(
    (k) =>
      !q ||
      k.toLowerCase().includes(q) ||
      (zh[k] ?? '').toLowerCase().includes(q) ||
      (en[k] ?? '').toLowerCase().includes(q)
  );

  const addKey = () => {
    const key = window.prompt(t(uiLang, 'keyCol') + ':', 'et_quest.chapter.quest.title');
    if (!key || !key.trim()) return;
    const clean = key.trim().replace(/^@/, '');
    setZh((prev) => ({ [clean]: prev[clean] ?? '', ...prev }));
    setEn((prev) => ({ [clean]: prev[clean] ?? '', ...prev }));
  };

  const removeKey = (k: string) => {
    setZh((prev) => {
      const next = { ...prev };
      delete next[k];
      return next;
    });
    setEn((prev) => {
      const next = { ...prev };
      delete next[k];
      return next;
    });
  };

  const handleSave = async () => {
    setSaving(true);
    try {
      await onSave(zh, en);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-panel" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <strong>{t(uiLang, 'langModalTitle')}</strong>
          <button className="btn btn-sm" onClick={onClose}>
            <X size={13} />
          </button>
        </div>

        <div style={{ display: 'flex', gap: 8, padding: '8px 12px', borderBottom: '1px solid var(--border)' }}>
          <input
            style={{ flex: 1 }}
            value={filter}
            placeholder={t(uiLang, 'searchKey')}
            onChange={(e) => setFilter(e.target.value)}
          />
          <button className="btn" onClick={addKey}>
            <Plus size={13} /> {t(uiLang, 'addKey')}
          </button>
          <button className="btn btn-primary" onClick={handleSave} disabled={saving}>
            <Save size={13} /> {t(uiLang, 'saveLang')}
          </button>
        </div>

        <div className="modal-body">
          <table className="lang-table">
            <thead>
              <tr>
                <th style={{ width: '32%' }}>{t(uiLang, 'keyCol')}</th>
                <th style={{ width: '31%' }}>zh_cn (简体中文)</th>
                <th style={{ width: '31%' }}>en_us (English)</th>
                <th style={{ width: '6%' }} />
              </tr>
            </thead>
            <tbody>
              {visibleKeys.map((k) => (
                <tr key={k}>
                  <td style={{ fontFamily: 'ui-monospace, monospace', fontSize: 11 }}>{k}</td>
                  <td>
                    <input
                      value={zh[k] ?? ''}
                      onChange={(e) => setZh((prev) => ({ ...prev, [k]: e.target.value }))}
                    />
                  </td>
                  <td>
                    <input
                      value={en[k] ?? ''}
                      onChange={(e) => setEn((prev) => ({ ...prev, [k]: e.target.value }))}
                    />
                  </td>
                  <td>
                    <button className="btn btn-danger btn-sm" onClick={() => removeKey(k)}>
                      <Trash2 size={11} />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
