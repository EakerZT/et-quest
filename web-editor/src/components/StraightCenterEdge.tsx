import { BaseEdge, useInternalNode, type EdgeProps } from '@xyflow/react';

export interface StraightCenterEdgeData extends Record<string, unknown> {
  hidden?: boolean;
}

export function StraightCenterEdge({
  id,
  source,
  target,
  selected,
  data,
}: EdgeProps) {
  const sourceNode = useInternalNode(source);
  const targetNode = useInternalNode(target);

  if (!sourceNode || !targetNode) {
    return null;
  }

  const sw = sourceNode.measured.width ?? 44;
  const sh = sourceNode.measured.height ?? 44;
  const tw = targetNode.measured.width ?? 44;
  const th = targetNode.measured.height ?? 44;

  const sx = sourceNode.internals.positionAbsolute.x + sw / 2;
  const sy = sourceNode.internals.positionAbsolute.y + sh / 2;
  const tx = targetNode.internals.positionAbsolute.x + tw / 2;
  const ty = targetNode.internals.positionAbsolute.y + th / 2;

  const edgeData = data as StraightCenterEdgeData | undefined;
  const isHidden = !!edgeData?.hidden;

  const dx = tx - sx;
  const dy = ty - sy;
  const len = Math.hypot(dx, dy);
  const mx = (sx + tx) / 2;
  const my = (sy + ty) / 2;
  const angleDeg = (Math.atan2(dy, dx) * 180) / Math.PI;

  const edgePath = `M ${sx} ${sy} L ${tx} ${ty}`;
  const strokeColor = selected ? '#60a5fa' : isHidden ? '#64748b' : '#7c8aa0';
  const arrowColor = selected ? '#93c5fd' : isHidden ? '#94a3b8' : '#60a5fa';

  return (
    <g className="straight-center-edge">
      <BaseEdge
        id={id}
        path={edgePath}
        interactionWidth={14}
        style={{
          stroke: strokeColor,
          strokeWidth: selected ? 2.6 : isHidden ? 1.6 : 2.2,
          strokeDasharray: isHidden ? '5 4' : undefined,
          opacity: isHidden && !selected ? 0.72 : 1,
        }}
      />
      {len > 14 && (
        <g transform={`translate(${mx}, ${my}) rotate(${angleDeg})`} style={{ pointerEvents: 'none' }}>
          <polygon
            points="6,0 -4,-4.5 -1.8,0 -4,4.5"
            fill={arrowColor}
            stroke="#13151a"
            strokeWidth={0.8}
            strokeLinejoin="round"
          />
        </g>
      )}
    </g>
  );
}
