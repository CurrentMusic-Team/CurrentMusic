import React, { useMemo, useState } from 'react';

export const PLATFORM_META = [
  { id: 'netease', label: '网易云音乐', color: '#e5484d' },
  { id: 'qqmusic', label: 'QQ 音乐', color: '#18a058' },
  { id: 'kugou', label: '酷狗概念版', color: '#2b6ef2' },
  { id: 'bilibili', label: '哔哩哔哩', color: '#f06292' },
  { id: 'ytmusic', label: 'YouTube Music', color: '#f59e0b' },
  { id: 'currenttv', label: 'CurrentTV 影视', color: '#8b5cf6' },
  { id: 'other', label: '历史 / 未归类', color: '#64748b' },
];

export const PLATFORM_COLORS = Object.fromEntries(PLATFORM_META.map(item => [item.id, item.color]));

export const DELIVERY_META = {
  served: { key: 'servedBytes', label: '服务端兜底中转 · 实测', shortLabel: '服务端兜底中转', color: '#5364db' },
  direct: { key: 'directEstimatedBytes', label: '服务端Cookie注入直连 · 估算', shortLabel: '服务端Cookie注入直连', color: '#10b981' },
};

export function formatBytes(value) {
  const num = Number(value) || 0;
  const units = ['B', 'KiB', 'MiB', 'GiB', 'TiB', 'PiB'];
  let unit = 0;
  let scaled = Math.abs(num);
  while (scaled >= 1024 && unit < units.length - 1) {
    scaled /= 1024;
    unit++;
  }
  const formatted = unit ? scaled.toFixed(scaled >= 100 ? 1 : 2) : String(Math.round(scaled));
  return `${num < 0 ? '-' : ''}${formatted} ${units[unit]}`;
}

export function formatAxisBytes(value) {
  const num = Math.max(0, Number(value) || 0);
  if (num === 0) return '0';
  const units = ['B', 'K', 'M', 'G', 'T', 'P'];
  let unit = 0;
  let scaled = num;
  while (scaled >= 1024 && unit < units.length - 1) {
    scaled /= 1024;
    unit++;
  }
  const text = unit === 0
    ? String(Math.round(scaled))
    : scaled >= 10 ? scaled.toFixed(0) : scaled.toFixed(1).replace(/\.0$/, '');
  return `${text}${units[unit]}`;
}

export function formatPercent(value, total) {
  if (!total || total <= 0 || !value || value <= 0) return '0%';
  const pct = (value / total) * 100;
  if (pct >= 10) return `${pct.toFixed(1)}%`;
  if (pct >= 1) return `${pct.toFixed(1)}%`;
  return pct < 0.1 ? '<0.1%' : `${pct.toFixed(2)}%`;
}

function niceByteStep(maxBytes, ticks = 4) {
  if (!(maxBytes > 0)) return { max: 1024, step: 256 };
  const units = [1, 1024, 1024 ** 2, 1024 ** 3, 1024 ** 4, 1024 ** 5];
  let unit = 1;
  for (const candidate of units) {
    if (maxBytes >= candidate) unit = candidate;
  }
  const scaled = maxBytes / unit;
  const rawStep = scaled / ticks;
  const exp = Math.floor(Math.log10(Math.max(rawStep, 1e-9)));
  const base = 10 ** exp;
  const frac = rawStep / base;
  const niceFrac = frac <= 1 ? 1 : frac <= 2 ? 2 : frac <= 2.5 ? 2.5 : frac <= 5 ? 5 : 10;
  const stepScaled = niceFrac * base;
  const niceMaxScaled = Math.ceil(scaled / stepScaled) * stepScaled;
  return { max: Math.max(1, niceMaxScaled * unit), step: Math.max(1, stepScaled * unit) };
}

function bucketPlatformValue(point, platformId) {
  const entry = point?.platforms?.[platformId];
  return {
    served: Number(entry?.servedBytes) || 0,
    direct: Number(entry?.directEstimatedBytes) || 0,
  };
}

function chooseTickIndices(length, maxTicks) {
  if (length <= 0) return [];
  if (length <= maxTicks) return Array.from({ length }, (_, i) => i);
  const indices = new Set();
  for (let i = 0; i < maxTicks; i++) {
    indices.add(Math.round(((length - 1) * i) / (maxTicks - 1)));
  }
  return Array.from(indices).sort((a, b) => a - b);
}

export function UsageTrendChart({
  series,
  since,
  mode,
  activePlatforms,
  platformMap,
  formatTime,
  formatDetailTime,
}) {
  const [hoverIdx, setHoverIdx] = useState(null);

  const chartData = useMemo(() => {
    const visible = (series || []).filter((point, idx, arr) =>
      idx === arr.length - 1 || (arr[idx + 1]?.t > since)
    );
    const items = visible.map(point => {
      const byPlatform = activePlatforms.map(pid => {
        const { served, direct } = bucketPlatformValue(point, pid);
        return { id: pid, served, direct, total: served + direct };
      });
      const served = byPlatform.reduce((sum, item) => sum + item.served, 0);
      const direct = byPlatform.reduce((sum, item) => sum + item.direct, 0);
      return {
        t: point.t,
        byPlatform,
        served,
        direct,
        total: served + direct,
      };
    });
    const peak = mode === 'lines'
      ? Math.max(0, ...items.flatMap(item => item.byPlatform.map(entry => entry.total)))
      : Math.max(0, ...items.map(item => item.total));
    const totalSum = items.reduce((sum, item) => sum + item.total, 0);
    return { items, peak, totalSum };
  }, [series, since, activePlatforms, mode]);

  const width = 760;
  const height = 286;
  const pad = { top: 20, right: 20, bottom: 38, left: 58 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;

  if (!chartData.items.length || chartData.totalSum <= 0) {
    return (
      <div className="usage-chart-empty" role="img" aria-label="暂无流量趋势数据">
        <span>当前周期与筛选条件下暂无流量数据</span>
      </div>
    );
  }

  const { max: yMax, step: yStep } = niceByteStep(chartData.peak, 4);
  const yTicks = [];
  for (let val = 0; val <= yMax + yStep * 0.01; val += yStep) {
    yTicks.push(val);
  }
  const yOf = value => pad.top + plotH - Math.min(plotH, (value / yMax) * plotH);
  const n = chartData.items.length;
  const slotW = plotW / n;
  const xCenter = idx => (n === 1 ? pad.left + plotW / 2 : pad.left + slotW * idx + slotW / 2);
  const barW = Math.max(4, Math.min(34, slotW * 0.62));
  const xTicks = chooseTickIndices(n, n <= 7 ? n : 6);

  const clampedHover = hoverIdx !== null && hoverIdx < n ? hoverIdx : null;
  const activeItem = clampedHover !== null ? chartData.items[clampedHover] : null;
  const tooltipPct = clampedHover !== null ? (xCenter(clampedHover) / width) * 100 : 50;
  const alignRight = tooltipPct > 64;

  const tooltipRows = (() => {
    if (!activeItem) return [];
    if (mode === 'delivery') {
      return [
        { id: 'served', label: DELIVERY_META.served.shortLabel, color: DELIVERY_META.served.color, value: activeItem.served },
        { id: 'direct', label: DELIVERY_META.direct.shortLabel, color: DELIVERY_META.direct.color, value: activeItem.direct },
      ].filter(row => row.value > 0);
    }
    return activeItem.byPlatform
      .filter(entry => entry.total > 0)
      .sort((a, b) => b.total - a.total)
      .map(entry => ({
        id: entry.id,
        label: platformMap[entry.id]?.label || entry.id,
        color: platformMap[entry.id]?.color || '#64748b',
        value: entry.total,
      }));
  })();

  const legendItems = mode === 'delivery'
    ? [
      { key: 'served', label: DELIVERY_META.served.label, color: DELIVERY_META.served.color },
      { key: 'direct', label: DELIVERY_META.direct.label, color: DELIVERY_META.direct.color },
    ]
    : activePlatforms.map(pid => ({
      key: pid,
      label: platformMap[pid]?.label || pid,
      color: platformMap[pid]?.color || '#64748b',
    }));

  return (
    <div className="usage-trend-wrap" onPointerLeave={() => setHoverIdx(null)}>
      <div className="usage-legend" aria-label="图例">
        {legendItems.map(item => (
          <span key={item.key} className="usage-legend-item">
            <i style={{ background: item.color }} />
            <span>{item.label}</span>
          </span>
        ))}
      </div>

      <div className="usage-svg-stage">
        <svg
          className="usage-svg"
          viewBox={`0 0 ${width} ${height}`}
          role="img"
          aria-label="多平台流量趋势图"
        >
          {/* Horizontal grid & Y axis ticks */}
          {yTicks.map(tick => {
            const y = yOf(tick);
            return (
              <g key={tick}>
                <line
                  x1={pad.left}
                  x2={width - pad.right}
                  y1={y}
                  y2={y}
                  className={tick === 0 ? 'usage-axis-base' : 'usage-grid-line'}
                />
                <text x={pad.left - 8} y={y + 4} textAnchor="end" className="usage-axis-text">
                  {formatAxisBytes(tick)}
                </text>
              </g>
            );
          })}

          {/* Hover band */}
          {clampedHover !== null && (
            mode === 'lines' ? (
              <line
                x1={xCenter(clampedHover)}
                x2={xCenter(clampedHover)}
                y1={pad.top}
                y2={pad.top + plotH}
                className="usage-hover-line"
              />
            ) : (
              <rect
                x={pad.left + slotW * clampedHover}
                y={pad.top}
                width={slotW}
                height={plotH}
                rx={4}
                className="usage-hover-band"
              />
            )
          )}

          {/* Stacked bars: platforms or delivery */}
          {mode !== 'lines' && chartData.items.map((item, idx) => {
            const x = xCenter(idx) - barW / 2;
            const segments = mode === 'delivery'
              ? [
                { key: 'served', value: item.served, color: DELIVERY_META.served.color },
                { key: 'direct', value: item.direct, color: DELIVERY_META.direct.color },
              ]
              : item.byPlatform.map(entry => ({
                key: entry.id,
                value: entry.total,
                color: platformMap[entry.id]?.color || '#64748b',
              }));
            let acc = 0;
            const nonZero = segments.filter(seg => seg.value > 0);
            return (
              <g key={item.t} className={clampedHover !== null && clampedHover !== idx ? 'usage-bar-dim' : undefined}>
                {nonZero.map((seg, segIdx) => {
                  const yBottom = yOf(acc);
                  acc += seg.value;
                  const yTop = yOf(acc);
                  const h = Math.max(1.5, yBottom - yTop);
                  const isTop = segIdx === nonZero.length - 1;
                  return (
                    <rect
                      key={seg.key}
                      x={x}
                      y={yTop}
                      width={barW}
                      height={h}
                      rx={isTop ? Math.min(4, barW / 3, h / 2) : 0}
                      fill={seg.color}
                    />
                  );
                })}
              </g>
            );
          })}

          {/* Multi-line comparison */}
          {mode === 'lines' && activePlatforms.map(pid => {
            const color = platformMap[pid]?.color || '#64748b';
            const points = chartData.items.map((item, idx) => {
              const entry = item.byPlatform.find(p => p.id === pid);
              const val = entry ? entry.total : 0;
              return { x: xCenter(idx), y: yOf(val), val, t: item.t };
            });
            const hasData = points.some(pt => pt.val > 0);
            if (!hasData) return null;
            const pathD = points
              .map((pt, i) => `${i === 0 ? 'M' : 'L'}${pt.x.toFixed(1)},${pt.y.toFixed(1)}`)
              .join(' ');
            return (
              <g key={pid}>
                <path d={pathD} fill="none" stroke={color} strokeWidth={2.25} strokeLinecap="round" strokeLinejoin="round" />
                {points.map((pt, idx) => {
                  const isHovered = clampedHover === idx;
                  if (!isHovered && n > 18 && pt.val <= 0) return null;
                  return (
                    <circle
                      key={pt.t}
                      cx={pt.x}
                      cy={pt.y}
                      r={isHovered ? 4.5 : n <= 16 ? 2.8 : 0}
                      fill={color}
                      stroke="var(--ifm-background-color)"
                      strokeWidth={isHovered ? 2 : 1.2}
                    />
                  );
                })}
              </g>
            );
          })}

          {/* X axis labels */}
          {xTicks.map(idx => (
            <text
              key={chartData.items[idx].t}
              x={xCenter(idx)}
              y={height - 12}
              textAnchor="middle"
              className="usage-axis-text"
            >
              {formatTime(chartData.items[idx].t)}
            </text>
          ))}

          {/* Invisible hit targets for pointer & keyboard */}
          {chartData.items.map((item, idx) => (
            <rect
              key={`hit-${item.t}`}
              x={pad.left + slotW * idx}
              y={pad.top}
              width={slotW}
              height={plotH}
              fill="transparent"
              className="usage-hit-zone"
              tabIndex={0}
              aria-label={`${formatDetailTime(item.t)} 合计 ${formatBytes(item.total)}`}
              onPointerEnter={() => setHoverIdx(idx)}
              onPointerMove={() => setHoverIdx(idx)}
              onPointerDown={() => setHoverIdx(idx)}
              onFocus={() => setHoverIdx(idx)}
              onBlur={() => setHoverIdx(null)}
            />
          ))}
        </svg>

        {activeItem && (
          <div
            className={`usage-tooltip ${alignRight ? 'align-right' : 'align-left'}`}
            style={{ left: `${tooltipPct}%` }}
            role="tooltip"
          >
            <div className="usage-tooltip-head">
              <strong>{formatDetailTime(activeItem.t)}</strong>
              <span>{formatBytes(activeItem.total)}</span>
            </div>
            {tooltipRows.length ? (
              <div className="usage-tooltip-rows">
                {tooltipRows.map(row => (
                  <div key={row.id} className="usage-tooltip-row">
                    <span><i style={{ background: row.color }} />{row.label}</span>
                    <b>{formatBytes(row.value)}</b>
                    <small>{formatPercent(row.value, activeItem.total)}</small>
                  </div>
                ))}
              </div>
            ) : (
              <div className="usage-tooltip-empty">该时段无媒体流量</div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}

export function UsageShareChart({ platformTotals, platforms, selectedIds, onSelectPlatform }) {
  const [hoverId, setHoverId] = useState(null);

  const items = useMemo(() => (
    platforms
      .map(plat => {
        const entry = platformTotals?.[plat.id];
        const served = Number(entry?.servedBytes) || 0;
        const direct = Number(entry?.directEstimatedBytes) || 0;
        return { ...plat, served, direct, total: served + direct };
      })
      .filter(item => item.total > 0)
      .sort((a, b) => b.total - a.total)
  ), [platformTotals, platforms]);

  const grandTotal = items.reduce((sum, item) => sum + item.total, 0);
  const size = 188;
  const stroke = 24;
  const radius = (size - stroke) / 2;
  const circumference = 2 * Math.PI * radius;

  if (!items.length || grandTotal <= 0) {
    return (
      <div className="usage-share-empty">
        <span>当前周期暂无分平台流量数据</span>
      </div>
    );
  }

  let offset = 0;
  const slices = items.map(item => {
    const ratio = item.total / grandTotal;
    const dash = Math.max(0, ratio * circumference);
    const slice = { ...item, ratio, dash, offset };
    offset += dash;
    return slice;
  });

  const focused = hoverId ? slices.find(s => s.id === hoverId) : null;
  const isAllSelected = selectedIds.length === 0;

  return (
    <div className="usage-share-wrap" onPointerLeave={() => setHoverId(null)}>
      <div className="usage-donut-box">
        <svg className="usage-donut-svg" viewBox={`0 0 ${size} ${size}`} role="img" aria-label="各平台流量占比环图">
          <circle
            cx={size / 2}
            cy={size / 2}
            r={radius}
            fill="none"
            className="usage-donut-track"
            strokeWidth={stroke}
          />
          {slices.map(slice => {
            const dimmed = (hoverId && hoverId !== slice.id)
              || (!hoverId && !isAllSelected && !selectedIds.includes(slice.id));
            return (
              <circle
                key={slice.id}
                cx={size / 2}
                cy={size / 2}
                r={radius}
                fill="none"
                stroke={slice.color}
                strokeWidth={hoverId === slice.id ? stroke + 4 : stroke}
                strokeDasharray={`${slice.dash} ${circumference}`}
                strokeDashoffset={-slice.offset}
                transform={`rotate(-90 ${size / 2} ${size / 2})`}
                className="usage-donut-slice"
                style={{ opacity: dimmed ? 0.28 : 1 }}
                onPointerEnter={() => setHoverId(slice.id)}
                onClick={() => onSelectPlatform(slice.id)}
              />
            );
          })}
        </svg>
        <div className="usage-donut-center">
          <span>{focused ? focused.label : '总媒体流量'}</span>
          <strong>{formatBytes(focused ? focused.total : grandTotal)}</strong>
          <small>{focused ? formatPercent(focused.total, grandTotal) : `${items.length} 个平台`}</small>
        </div>
      </div>

      <div className="usage-share-list">
        {slices.map(item => {
          const selected = selectedIds.includes(item.id);
          return (
            <button
              key={item.id}
              type="button"
              className={`usage-share-item ${selected ? 'is-selected' : ''}`}
              onPointerEnter={() => setHoverId(item.id)}
              onPointerLeave={() => setHoverId(null)}
              onClick={() => onSelectPlatform(item.id)}
            >
              <div className="usage-share-row-top">
                <span className="usage-share-name">
                  <i style={{ background: item.color }} />
                  {item.label}
                </span>
                <span className="usage-share-val">
                  <b>{formatBytes(item.total)}</b>
                  <small>{formatPercent(item.total, grandTotal)}</small>
                </span>
              </div>
              <div className="usage-share-bar">
                <i style={{ width: `${Math.max(2, item.ratio * 100)}%`, background: item.color }} />
              </div>
              <div className="usage-share-sub">
                <span>兜底中转 {formatBytes(item.served)}</span>
                <span>Cookie注入直连 {formatBytes(item.direct)}</span>
              </div>
            </button>
          );
        })}
      </div>
    </div>
  );
}
