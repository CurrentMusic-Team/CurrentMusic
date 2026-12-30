import React, { useEffect, useMemo, useState } from 'react';
import Layout from '@theme/Layout';
import Link from '@docusaurus/Link';
import {
  DELIVERY_META,
  PLATFORM_COLORS,
  PLATFORM_META,
  UsageShareChart,
  UsageTrendChart,
  formatBytes,
  formatPercent,
} from '../components/UsageCharts';

const periods = { year: '今年', month: '本月', week: '本周', day: '今日' };
const zone = { timeZone: 'Asia/Shanghai' };
const date = new Intl.DateTimeFormat('zh-CN', { ...zone, year: 'numeric', month: 'numeric', day: 'numeric' });
const count = new Intl.NumberFormat('zh-CN');
const labels = {
  year: new Intl.DateTimeFormat('zh-CN', { ...zone, month: 'short' }),
  month: new Intl.DateTimeFormat('zh-CN', { ...zone, month: 'numeric', day: 'numeric' }),
  week: new Intl.DateTimeFormat('zh-CN', { ...zone, month: 'numeric', day: 'numeric' }),
  day: new Intl.DateTimeFormat('zh-CN', { ...zone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }),
};
const detailLabels = {
  year: new Intl.DateTimeFormat('zh-CN', { ...zone, year: 'numeric', month: 'long' }),
  month: new Intl.DateTimeFormat('zh-CN', { ...zone, month: 'numeric', day: 'numeric' }),
  week: new Intl.DateTimeFormat('zh-CN', { ...zone, month: 'numeric', day: 'numeric', weekday: 'short' }),
  day: new Intl.DateTimeFormat('zh-CN', { ...zone, month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }),
};

function normalizePlatforms(data) {
  const remote = Array.isArray(data?.platforms) ? data.platforms : [];
  if (!remote.length) return PLATFORM_META;
  const seen = new Set();
  const merged = [];
  for (const item of remote) {
    if (!item?.id || seen.has(item.id)) continue;
    seen.add(item.id);
    merged.push({
      id: item.id,
      label: item.label || item.id,
      color: PLATFORM_COLORS[item.id] || '#64748b',
    });
  }
  for (const fallback of PLATFORM_META) {
    if (!seen.has(fallback.id)) merged.push(fallback);
  }
  return merged;
}

function normalizePeriod(period, platformList) {
  if (!period) return null;
  const total = period.total || { apiCalls: 0, servedBytes: 0, directEstimatedBytes: 0 };
  const hasRemotePlatforms = period.platforms && typeof period.platforms === 'object';
  const platforms = {};
  for (const plat of platformList) {
    const entry = hasRemotePlatforms ? period.platforms[plat.id] : null;
    platforms[plat.id] = {
      servedBytes: Number(entry?.servedBytes) || 0,
      directEstimatedBytes: Number(entry?.directEstimatedBytes) || 0,
    };
  }
  if (!hasRemotePlatforms) {
    platforms.other = {
      servedBytes: Number(total.servedBytes) || 0,
      directEstimatedBytes: Number(total.directEstimatedBytes) || 0,
    };
  }
  const series = (period.series || []).map(point => {
    if (point.platforms && typeof point.platforms === 'object') return point;
    const served = Number(point.servedBytes) || 0;
    const direct = Number(point.directEstimatedBytes) || 0;
    return {
      ...point,
      platforms: served || direct ? { other: { servedBytes: served, directEstimatedBytes: direct } } : {},
    };
  });
  return { ...period, total, platforms, series };
}

function sumPlatforms(map, ids) {
  let servedBytes = 0;
  let directEstimatedBytes = 0;
  for (const id of ids) {
    const entry = map?.[id];
    if (!entry) continue;
    servedBytes += Number(entry.servedBytes) || 0;
    directEstimatedBytes += Number(entry.directEstimatedBytes) || 0;
  }
  return { servedBytes, directEstimatedBytes, totalBytes: servedBytes + directEstimatedBytes };
}

export default function Usage() {
  const [range, setRange] = useState('day');
  const [data, setData] = useState(null);
  const [failed, setFailed] = useState(false);
  const [multiMode, setMultiMode] = useState(false);
  const [selectedIds, setSelectedIds] = useState([]);
  const [chartMode, setChartMode] = useState('stacked');

  useEffect(() => {
    const abort = new AbortController();
    let timer;
    async function refresh() {
      try {
        const response = await fetch('/cm/usage', { signal: abort.signal });
        if (!response.ok) throw new Error('HTTP ' + response.status);
        const result = await response.json();
        if (!result?.periods?.day) throw new Error('Malformed usage response');
        setData(result);
        setFailed(false);
      } catch {
        if (!abort.signal.aborted) setFailed(true);
      } finally {
        if (!abort.signal.aborted) timer = setTimeout(refresh, 30000);
      }
    }
    refresh();
    return () => { clearTimeout(timer); abort.abort(); };
  }, []);

  const platforms = useMemo(() => normalizePlatforms(data), [data]);
  const platformMap = useMemo(
    () => Object.fromEntries(platforms.map(item => [item.id, item])),
    [platforms],
  );
  const period = useMemo(
    () => normalizePeriod(data?.periods?.[range], platforms),
    [data, range, platforms],
  );

  const visibleFilterPlatforms = useMemo(() => {
    if (!period) return platforms.filter(p => p.id !== 'other');
    return platforms.filter(p => {
      if (p.id !== 'other') return true;
      const entry = period.platforms.other;
      return (entry?.servedBytes || 0) + (entry?.directEstimatedBytes || 0) > 0
        || selectedIds.includes('other');
    });
  }, [platforms, period, selectedIds]);

  const activePlatformIds = useMemo(() => {
    if (selectedIds.length === 0) return platforms.map(p => p.id);
    return selectedIds.filter(id => platformMap[id]);
  }, [selectedIds, platforms, platformMap]);

  const isSingleView = selectedIds.length === 1;
  const isCompareView = multiMode && selectedIds.length > 1;
  const isAllView = selectedIds.length === 0;

  const effectiveChartMode = useMemo(() => {
    if (isSingleView && chartMode === 'lines') return 'delivery';
    return chartMode;
  }, [isSingleView, chartMode]);

  const allTotalBytes = period
    ? (Number(period.total.servedBytes) || 0) + (Number(period.total.directEstimatedBytes) || 0)
    : 0;
  const selectedTotals = period
    ? (isAllView
      ? {
        servedBytes: Number(period.total.servedBytes) || 0,
        directEstimatedBytes: Number(period.total.directEstimatedBytes) || 0,
        totalBytes: allTotalBytes,
      }
      : sumPlatforms(period.platforms, activePlatformIds))
    : null;

  function handleSelectAll() {
    setSelectedIds([]);
    if (!multiMode && chartMode === 'delivery') setChartMode('stacked');
  }

  function handleSelectPlatform(id) {
    if (multiMode) {
      setSelectedIds(prev => (prev.includes(id) ? prev.filter(item => item !== id) : [...prev, id]));
      return;
    }
    if (selectedIds.length === 1 && selectedIds[0] === id) {
      handleSelectAll();
    } else {
      setSelectedIds([id]);
      setChartMode('delivery');
    }
  }

  function handleToggleMultiMode(nextMulti) {
    setMultiMode(nextMulti);
    if (!nextMulti && selectedIds.length > 1) {
      setSelectedIds([selectedIds[0]]);
      setChartMode('delivery');
    } else if (nextMulti && selectedIds.length === 0) {
      const top = visibleFilterPlatforms
        .map(p => {
          const entry = period?.platforms?.[p.id];
          return { id: p.id, bytes: (entry?.servedBytes || 0) + (entry?.directEstimatedBytes || 0) };
        })
        .filter(item => item.bytes > 0)
        .sort((a, b) => b.bytes - a.bytes)
        .slice(0, 3)
        .map(item => item.id);
      setSelectedIds(top);
      setChartMode(top.length >= 2 ? 'lines' : 'stacked');
    } else if (nextMulti && chartMode === 'delivery') {
      setChartMode('lines');
    }
  }

  const formatTime = ts => labels[range].format(ts * 1000);
  const formatDetailTime = ts => detailLabels[range].format(ts * 1000);

  const selectionSummary = isAllView
    ? '全部平台'
    : activePlatformIds.map(id => platformMap[id]?.label || id).join('、');

  const summaryRows = useMemo(() => {
    if (!period) return [];
    return platforms
      .map(plat => {
        const entry = period.platforms[plat.id] || { servedBytes: 0, directEstimatedBytes: 0 };
        const served = entry.servedBytes;
        const direct = entry.directEstimatedBytes;
        return { ...plat, served, direct, total: served + direct };
      })
      .sort((a, b) => {
        if (b.total !== a.total) return b.total - a.total;
        return platforms.findIndex(p => p.id === a.id) - platforms.findIndex(p => p.id === b.id);
      });
  }, [period, platforms]);

  return (
    <Layout title="服务用量" description="CurrentMusic API 调用次数与分平台歌曲流量统计">
      <main className="usage-page">
        <header className="usage-hero">
          <div>
            <h1>服务用量</h1>
            <p>
              按北京时间统计 CurrentMusic 全站 API 调用次数，以及分平台的服务端兜底中转（实测）与服务端Cookie注入直连（估算）媒体流量。
              <Link to="/reference/guide-usage-api">查看统计口径</Link>
            </p>
          </div>
          <span className={`usage-status ${failed ? 'is-error' : ''}`} role="status">
            {failed ? (data ? '更新失败 · 显示上次统计' : '暂时无法读取统计')
              : (data ? `自 ${date.format(data.since * 1000)} 起采集 · 30s 自动刷新` : '正在读取统计…')}
          </span>
        </header>

        <section className="usage-controls" aria-label="统计筛选">
          <div className="usage-periods" role="group" aria-label="统计周期">
            {Object.entries(periods).map(([key, label]) => (
              <button
                key={key}
                type="button"
                aria-pressed={key === range}
                onClick={() => setRange(key)}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="usage-mode-switch" role="group" aria-label="平台筛选模式">
            <button
              type="button"
              aria-pressed={!multiMode}
              onClick={() => handleToggleMultiMode(false)}
            >
              单选查看
            </button>
            <button
              type="button"
              aria-pressed={multiMode}
              onClick={() => handleToggleMultiMode(true)}
            >
              多平台对比
            </button>
          </div>
        </section>

        {period && (
          <>
            <section className="usage-platform-bar" aria-label="平台筛选">
              <button
                type="button"
                className={`usage-plat-pill ${isAllView ? 'is-active' : ''}`}
                aria-pressed={isAllView}
                onClick={handleSelectAll}
              >
                <span>全部平台</span>
                <small>{formatBytes(allTotalBytes)}</small>
              </button>
              {visibleFilterPlatforms.map(plat => {
                const entry = period.platforms[plat.id];
                const bytes = (entry?.servedBytes || 0) + (entry?.directEstimatedBytes || 0);
                const active = selectedIds.includes(plat.id);
                return (
                  <button
                    key={plat.id}
                    type="button"
                    className={`usage-plat-pill ${active ? 'is-active' : ''}`}
                    aria-pressed={active}
                    onClick={() => handleSelectPlatform(plat.id)}
                  >
                    <i style={{ background: plat.color }} />
                    <span>{plat.label}</span>
                    <small>{formatBytes(bytes)}</small>
                  </button>
                );
              })}
            </section>

            <section className="usage-totals" aria-label="汇总指标">
              <div className="usage-kpi">
                <span>API 调用次数</span>
                <strong>{count.format(period.total.apiCalls)} 次</strong>
                <small>{isAllView ? '到达后端的请求' : '全站汇总（不按平台拆分）'}</small>
              </div>
              <div className="usage-kpi usage-kpi-highlight">
                <span>{isAllView ? '媒体流量合计' : `所选流量合计`}</span>
                <strong>{formatBytes(selectedTotals.totalBytes)}</strong>
                <small>
                  {isAllView
                    ? '兜底中转 + Cookie注入直连'
                    : `${selectionSummary} · 占全站 ${formatPercent(selectedTotals.totalBytes, allTotalBytes)}`}
                </small>
              </div>
              <div className="usage-kpi">
                <span>{DELIVERY_META.served.label}</span>
                <strong>{formatBytes(selectedTotals.servedBytes)}</strong>
                <small>占当前合计 {formatPercent(selectedTotals.servedBytes, selectedTotals.totalBytes)}</small>
              </div>
              <div className="usage-kpi">
                <span>{DELIVERY_META.direct.label}</span>
                <strong>{formatBytes(selectedTotals.directEstimatedBytes)}</strong>
                <small>占当前合计 {formatPercent(selectedTotals.directEstimatedBytes, selectedTotals.totalBytes)}</small>
              </div>
            </section>

            <section className="usage-workbench" aria-label="流量可视化图表">
              <div className="usage-card usage-card-trend">
                <div className="usage-card-head">
                  <div>
                    <h2>流量趋势</h2>
                    <p>{periods[range]} · {selectionSummary}</p>
                  </div>
                  <div className="usage-periods usage-chart-modes" role="group" aria-label="图表视图">
                    <button
                      type="button"
                      aria-pressed={effectiveChartMode === 'stacked'}
                      onClick={() => setChartMode('stacked')}
                    >
                      堆叠柱状
                    </button>
                    {!isSingleView && (
                      <button
                        type="button"
                        aria-pressed={effectiveChartMode === 'lines'}
                        onClick={() => setChartMode('lines')}
                      >
                        多线对比
                      </button>
                    )}
                    <button
                      type="button"
                      aria-pressed={effectiveChartMode === 'delivery'}
                      onClick={() => setChartMode('delivery')}
                    >
                      传输方式
                    </button>
                  </div>
                </div>
                <UsageTrendChart
                  series={period.series}
                  since={data.since}
                  mode={effectiveChartMode}
                  activePlatforms={activePlatformIds}
                  platformMap={platformMap}
                  formatTime={formatTime}
                  formatDetailTime={formatDetailTime}
                />
              </div>

              <div className="usage-card usage-card-share">
                <div className="usage-card-head">
                  <div>
                    <h2>平台流量分布</h2>
                    <p>{periods[range]} · 点击条目联动筛选</p>
                  </div>
                </div>
                <UsageShareChart
                  platformTotals={period.platforms}
                  platforms={platforms}
                  selectedIds={selectedIds}
                  onSelectPlatform={handleSelectPlatform}
                />
              </div>
            </section>

            <section className="usage-section">
              <div className="usage-section-head">
                <h2>分平台流量汇总</h2>
                <span>{periods[range]} · 全站合计 {formatBytes(allTotalBytes)}</span>
              </div>
              <div className="usage-table usage-card">
                <table aria-label={`${periods[range]}分平台流量汇总`}>
                  <thead>
                    <tr>
                      <th scope="col">平台</th>
                      <th scope="col">流量合计</th>
                      <th scope="col">全站占比</th>
                      <th scope="col">{DELIVERY_META.served.label}</th>
                      <th scope="col">{DELIVERY_META.direct.label}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {summaryRows.map(row => {
                      const active = selectedIds.includes(row.id);
                      return (
                        <tr
                          key={row.id}
                          className={`usage-summary-row ${active ? 'is-selected' : ''}`}
                          onClick={() => handleSelectPlatform(row.id)}
                        >
                          <th scope="row">
                            <span className="usage-table-plat">
                              <i style={{ background: row.color }} />
                              {row.label}
                            </span>
                          </th>
                          <td><strong>{formatBytes(row.total)}</strong></td>
                          <td>{formatPercent(row.total, allTotalBytes)}</td>
                          <td>{formatBytes(row.served)}</td>
                          <td>{formatBytes(row.direct)}</td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </section>

            <section className="usage-section">
              <div className="usage-section-head">
                <h2>{periods[range]}明细</h2>
                <span>{isCompareView ? `对比视图：${selectionSummary}` : selectionSummary}</span>
              </div>
              <div className="usage-table usage-card">
                <table aria-label={`${periods[range]}服务用量明细`}>
                  <thead>
                    {isCompareView ? (
                      <tr>
                        <th scope="col">时间</th>
                        <th scope="col">所选合计</th>
                        {activePlatformIds.map(id => (
                          <th key={id} scope="col">{platformMap[id]?.label || id}</th>
                        ))}
                      </tr>
                    ) : isSingleView ? (
                      <tr>
                        <th scope="col">时间</th>
                        <th scope="col">流量合计</th>
                        <th scope="col">{DELIVERY_META.served.shortLabel}</th>
                        <th scope="col">{DELIVERY_META.direct.shortLabel}</th>
                        <th scope="col">全站占比</th>
                      </tr>
                    ) : (
                      <tr>
                        <th scope="col">时间</th>
                        <th scope="col">API 调用</th>
                        <th scope="col">流量合计</th>
                        <th scope="col">{DELIVERY_META.served.shortLabel}</th>
                        <th scope="col">{DELIVERY_META.direct.shortLabel}</th>
                      </tr>
                    )}
                  </thead>
                  <tbody>
                    {period.series.map((point, i) => {
                      const recorded = i === period.series.length - 1 || period.series[i + 1].t > data.since;
                      const pointAllTotal = (Number(point.servedBytes) || 0) + (Number(point.directEstimatedBytes) || 0);
                      const pointSelected = sumPlatforms(point.platforms, activePlatformIds);
                      return (
                        <tr key={point.t}>
                          <th scope="row">{formatTime(point.t)}</th>
                          {isCompareView ? (
                            <>
                              <td>{recorded ? formatBytes(pointSelected.totalBytes) : '—'}</td>
                              {activePlatformIds.map(id => {
                                const entry = point.platforms?.[id];
                                const bytes = (Number(entry?.servedBytes) || 0) + (Number(entry?.directEstimatedBytes) || 0);
                                return <td key={id}>{recorded ? formatBytes(bytes) : '—'}</td>;
                              })}
                            </>
                          ) : isSingleView ? (
                            <>
                              <td>{recorded ? formatBytes(pointSelected.totalBytes) : '—'}</td>
                              <td>{recorded ? formatBytes(pointSelected.servedBytes) : '—'}</td>
                              <td>{recorded ? formatBytes(pointSelected.directEstimatedBytes) : '—'}</td>
                              <td>{recorded ? formatPercent(pointSelected.totalBytes, pointAllTotal) : '—'}</td>
                            </>
                          ) : (
                            <>
                              <td>{recorded ? `${count.format(point.apiCalls)} 次` : '—'}</td>
                              <td>{recorded ? formatBytes(pointAllTotal) : '—'}</td>
                              <td>{recorded ? formatBytes(point.servedBytes) : '—'}</td>
                              <td>{recorded ? formatBytes(point.directEstimatedBytes) : '—'}</td>
                            </>
                          )}
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            </section>
          </>
        )}
      </main>
    </Layout>
  );
}
