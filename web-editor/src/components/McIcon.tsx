import { useEffect, useState } from 'react';
import { Box, Droplets } from 'lucide-react';
import { fluidIconUrl, itemIconUrl } from '../api';

interface Props {
  kind?: 'item' | 'fluid';
  id?: string;
  components?: Record<string, unknown>;
  size?: number;
}

export function McIcon({ kind = 'item', id, components, size = 20 }: Props) {
  const [failed, setFailed] = useState(false);
  const url = kind === 'fluid' ? fluidIconUrl(id, components) : itemIconUrl(id, components);

  useEffect(() => {
    setFailed(false);
  }, [url]);

  if (!url || failed) {
    return (
      <span
        className="mc-icon-fallback"
        style={{ width: size, height: size }}
        title={id ?? ''}
      >
        {kind === 'fluid' ? <Droplets size={Math.max(12, size - 6)} /> : <Box size={Math.max(12, size - 6)} />}
      </span>
    );
  }

  return (
    <img
      src={url}
      alt={id ?? ''}
      title={id ?? ''}
      width={size}
      height={size}
      draggable={false}
      className="mc-icon-img"
      onError={() => setFailed(true)}
    />
  );
}
