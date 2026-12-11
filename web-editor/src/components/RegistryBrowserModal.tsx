import { useCallback, useEffect, useRef, useState } from 'react';
import { Backpack, RefreshCw, Search, X } from 'lucide-react';
import { api, type PlayerInventoryResponse } from '../api';
import { t, type UiLang } from '../i18n';
import type { RegistryEntry } from '../types';
import { McIcon } from './McIcon';

export type RegistryKind = 'item' | 'fluid' | 'item_tag' | 'fluid_tag';

interface ModalProps {
  uiLang: UiLang;
  kind: RegistryKind;
  currentValue: string;
  onSelect: (id: string) => void;
  onClose: () => void;
}

export function RegistryBrowserModal({ uiLang, kind, currentValue, onSelect, onClose }: ModalProps) {
  const [query, setQuery] = useState('');
  const [entries, setEntries] = useState<RegistryEntry[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [inventory, setInventory] = useState<PlayerInventoryResponse | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  const loadInventory = useCallback(async () => {
    if (kind !== 'item' && kind !== 'fluid') return;
    try {
      const inv = await api.getPlayerInventory();
      setInventory(inv);
    } catch {
      setInventory(null);
    }
  }, [kind]);

  useEffect(() => {
    inputRef.current?.focus();
    loadInventory();
  }, [loadInventory]);

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      setLoading(true);
      try {
        // Support "@modid query" JIV-style syntax
        let q = query.trim();
        let modFilter = '';
        if (q.startsWith('@')) {
          const sp = q.indexOf(' ');
          if (sp > 0) {
            modFilter = q.slice(1, sp);
            q = q.slice(sp + 1).trim();
          } else {
            modFilter = q.slice(1);
            q = '';
          }
        }

        if (kind === 'item') {
          const res = await api.searchItems(q, modFilter, 120);
          if (!cancelled) {
            setEntries(res.items);
            setTotal(res.total);
          }
        } else if (kind === 'fluid') {
          const res = await api.searchFluids(q, 120);
          if (!cancelled) {
            setEntries(res.fluids);
            setTotal(res.total);
          }
        } else {
          const res = await api.searchTags(kind === 'fluid_tag' ? 'fluid' : 'item', q, 120);
          if (!cancelled) {
            setEntries(res.tags.map((id) => ({ id })));
            setTotal(res.tags.length);
          }
        }
      } catch {
        if (!cancelled) {
          setEntries([]);
          setTotal(0);
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    }, 120);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [kind, query]);

  const isVisualGrid = kind === 'item' || kind === 'fluid';
  const titleMap: Record<RegistryKind, string> = {
    item: uiLang === 'zh' ? '选择物品 (JIV 注册表)' : 'Select Item (Live Registry)',
    fluid: uiLang === 'zh' ? '选择流体 (JIV 注册表)' : 'Select Fluid (Live Registry)',
    item_tag: uiLang === 'zh' ? '选择物品标签 (Item Tag)' : 'Select Item Tag',
    fluid_tag: uiLang === 'zh' ? '选择流体标签 (Fluid Tag)' : 'Select Fluid Tag',
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-panel" style={{ width: 'min(760px, 94vw)' }} onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <strong>{titleMap[kind]}</strong>
          <button className="btn btn-sm" onClick={onClose}>
            <X size={13} />
          </button>
        </div>

        <div className="jiv-search-bar">
          <Search size={14} color="#939bb0" />
          <input
            ref={inputRef}
            value={query}
            placeholder={
              uiLang === 'zh'
                ? '搜索名称或 ID（支持 @modid 过滤，如 @minecraft 木）...'
                : 'Search name or ID (supports @modid filter, e.g. @minecraft log)...'
            }
            onChange={(e) => setQuery(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Escape') onClose();
              if (e.key === 'Enter' && entries.length > 0) {
                onSelect(entries[0].id);
                onClose();
              }
            }}
          />
          <span className="pill">
            {loading ? '...' : `${entries.length} / ${total}`}
          </span>
        </div>

        <div className="modal-body">
          {isVisualGrid && inventory && (() => {
            const rawList = kind === 'fluid' ? inventory.fluids : inventory.items;
            const qLower = query.trim().toLowerCase();
            const filtered = rawList.filter(
              (e) =>
                !qLower ||
                e.id.toLowerCase().includes(qLower) ||
                (e.name ?? '').toLowerCase().includes(qLower)
            );
            return (
              <div style={{ marginBottom: 14 }}>
                <div className="section-title" style={{ marginBottom: 6 }}>
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                    <Backpack size={12} color="#60a5fa" />
                    {uiLang === 'zh'
                      ? `当前玩家背包${inventory.player ? ` (${inventory.player})` : ''} · ${filtered.length}`
                      : `Player Inventory${inventory.player ? ` (${inventory.player})` : ''} · ${filtered.length}`}
                  </span>
                  <button type="button" className="btn btn-sm" onClick={loadInventory}>
                    <RefreshCw size={11} /> {uiLang === 'zh' ? '刷新背包' : 'Refresh'}
                  </button>
                </div>
                {filtered.length > 0 ? (
                  <div className="jiv-grid">
                    {filtered.map((entry) => {
                      const active = entry.id === currentValue;
                      const badge =
                        'count' in entry
                          ? `×${entry.count}`
                          : 'amount' in entry
                            ? `${entry.amount}mB`
                            : '';
                      return (
                        <button
                          key={`inv-${entry.id}`}
                          type="button"
                          className={`jiv-tile ${active ? 'active' : ''}`}
                          style={{ borderColor: active ? '#60a5fa' : '#3b5278' }}
                          title={`${entry.name ? entry.name + '\n' : ''}${entry.id}`}
                          onClick={() => {
                            onSelect(entry.id);
                            onClose();
                          }}
                        >
                          <McIcon kind={kind === 'fluid' ? 'fluid' : 'item'} id={entry.id} size={32} />
                          <span className="jiv-tile-name">{entry.name || entry.id.split(':')[1] || entry.id}</span>
                          <span className="jiv-tile-id">{badge || entry.id}</span>
                        </button>
                      );
                    })}
                  </div>
                ) : (
                  <div style={{ fontSize: 11, color: 'var(--muted)', padding: '4px 2px' }}>
                    {uiLang === 'zh'
                      ? kind === 'fluid'
                        ? '背包中暂无流体桶'
                        : '背包中无匹配物品'
                      : kind === 'fluid'
                        ? 'No fluid buckets in inventory'
                        : 'No matching items in inventory'}
                  </div>
                )}
              </div>
            );
          })()}

          {isVisualGrid && (
            <div className="section-title" style={{ marginBottom: 6 }}>
              <span>{uiLang === 'zh' ? '全部注册表' : 'All Registry Entries'}</span>
            </div>
          )}

          {isVisualGrid ? (
            <div className="jiv-grid">
              {entries.map((entry) => {
                const active = entry.id === currentValue;
                return (
                  <button
                    key={entry.id}
                    type="button"
                    className={`jiv-tile ${active ? 'active' : ''}`}
                    title={`${entry.name ? entry.name + '\n' : ''}${entry.id}`}
                    onClick={() => {
                      onSelect(entry.id);
                      onClose();
                    }}
                  >
                    <McIcon kind={kind === 'fluid' ? 'fluid' : 'item'} id={entry.id} size={32} />
                    <span className="jiv-tile-name">{entry.name || entry.id.split(':')[1] || entry.id}</span>
                    <span className="jiv-tile-id">{entry.id}</span>
                  </button>
                );
              })}
            </div>
          ) : (
            <div className="jiv-tag-list">
              {entries.map((entry) => (
                <button
                  key={entry.id}
                  type="button"
                  className={`jiv-tag-row ${entry.id === currentValue ? 'active' : ''}`}
                  onClick={() => {
                    onSelect(entry.id);
                    onClose();
                  }}
                >
                  <span>#{entry.id}</span>
                </button>
              ))}
            </div>
          )}

          {!loading && entries.length === 0 && (
            <div style={{ textAlign: 'center', color: 'var(--muted)', padding: 28 }}>
              {uiLang === 'zh' ? '未找到匹配项' : 'No matching entries'}
            </div>
          )}
        </div>

        <div className="modal-footer">
          <span style={{ fontSize: 11, color: 'var(--muted)' }}>
            {currentValue ? `${uiLang === 'zh' ? '当前' : 'Current'}: ${currentValue}` : ''}
          </span>
          <div style={{ display: 'flex', gap: 6 }}>
            {currentValue && (
              <button
                className="btn btn-sm"
                onClick={() => {
                  onSelect('');
                  onClose();
                }}
              >
                {uiLang === 'zh' ? '清空' : 'Clear'}
              </button>
            )}
            <button className="btn btn-sm" onClick={onClose}>
              {t(uiLang, 'close')}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}

interface ButtonProps {
  uiLang: UiLang;
  kind: RegistryKind;
  value: string;
  placeholder?: string;
  onChange: (value: string) => void;
}

export function RegistryPickerButton({ uiLang, kind, value, placeholder, onChange }: ButtonProps) {
  const [open, setOpen] = useState(false);
  const showIcon = kind === 'item' || kind === 'fluid';

  return (
    <>
      <button
        type="button"
        className="registry-trigger"
        onClick={() => setOpen(true)}
        title={value || placeholder}
      >
        {showIcon && <McIcon kind={kind === 'fluid' ? 'fluid' : 'item'} id={value} size={20} />}
        <span className="registry-trigger-text">
          {value || placeholder || (uiLang === 'zh' ? '点击搜索选择...' : 'Click to search...')}
        </span>
        <Search size={13} color="#939bb0" style={{ flexShrink: 0 }} />
      </button>

      {open && (
        <RegistryBrowserModal
          uiLang={uiLang}
          kind={kind}
          currentValue={value}
          onSelect={onChange}
          onClose={() => setOpen(false)}
        />
      )}
    </>
  );
}
