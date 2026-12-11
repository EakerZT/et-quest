import { useEffect, useState } from 'react';
import { api } from '../api';
import type { RegistryEntry } from '../types';
import { McIcon } from './McIcon';

interface Props {
  kind: 'item' | 'fluid' | 'item_tag' | 'fluid_tag';
  value: string;
  placeholder?: string;
  onChange: (value: string) => void;
}

export function RegistryPicker({ kind, value, placeholder, onChange }: Props) {
  const [open, setOpen] = useState(false);
  const [options, setOptions] = useState<RegistryEntry[]>([]);

  useEffect(() => {
    if (!open) return;
    const handle = setTimeout(async () => {
      try {
        if (kind === 'item') {
          const res = await api.searchItems(value);
          setOptions(res.items);
        } else if (kind === 'fluid') {
          const res = await api.searchFluids(value);
          setOptions(res.fluids);
        } else {
          const res = await api.searchTags(kind === 'fluid_tag' ? 'fluid' : 'item', value);
          setOptions(res.tags.map((id) => ({ id })));
        }
      } catch {
        setOptions([]);
      }
    }, 150);
    return () => clearTimeout(handle);
  }, [kind, value, open]);

  const showIcon = kind === 'item' || kind === 'fluid';

  return (
    <div className="picker-dropdown">
      <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
        {showIcon && <McIcon kind={kind === 'fluid' ? 'fluid' : 'item'} id={value} size={18} />}
        <input
          value={value}
          placeholder={placeholder ?? 'Search registry...'}
          onFocus={() => setOpen(true)}
          onBlur={() => setTimeout(() => setOpen(false), 160)}
          onChange={(e) => onChange(e.target.value)}
        />
      </div>
      {open && options.length > 0 && (
        <div className="picker-list">
          {options.map((opt) => (
            <div
              key={opt.id}
              className="picker-option"
              onMouseDown={(e) => {
                e.preventDefault();
                onChange(opt.id);
                setOpen(false);
              }}
            >
              <span style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
                {showIcon && <McIcon kind={kind === 'fluid' ? 'fluid' : 'item'} id={opt.id} size={16} />}
                <span style={{ overflow: 'hidden', textOverflow: 'ellipsis' }}>{opt.id}</span>
              </span>
              {opt.name && <span style={{ color: '#939bb0', flexShrink: 0 }}>{opt.name}</span>}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
