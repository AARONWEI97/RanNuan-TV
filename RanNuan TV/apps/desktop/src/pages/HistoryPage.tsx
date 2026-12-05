import { Link, useNavigate } from 'react-router-dom';
import { getHistoryDay, useHistoryStore } from 'shared';
import type { HistoryEntry } from 'shared';
import { Clock, Trash2, X } from 'lucide-react';
import { useState } from 'react';
import { playerLink, itemSiteName } from '../utils/navigate';
import { proxyImg } from '../utils/imageProxy';
import HoverPreview, { mediaPreviewProps } from '../components/media/HoverPreview';

/** 格式化秒数为 mm:ss 或 h:mm:ss */
function formatTime(seconds: number): string {
  if (!seconds || seconds <= 0) return '00:00';
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  const s = Math.floor(seconds % 60);
  if (h > 0) return `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  return `${m}:${String(s).padStart(2, '0')}`;
}

export default function HistoryPage() {
  const { entries, clearHistory, clearHistoryDay, removeFromHistory } = useHistoryStore();
  const navigate = useNavigate();
  const [pendingDelete, setPendingDelete] = useState<
    { type: 'all' } | { type: 'day'; day: string | null } | { type: 'entry'; item: HistoryEntry['item'] } | null
  >(null);
  const entriesByDay = new Map<string | null, HistoryEntry[]>();
  for (const entry of entries) {
    const day = getHistoryDay(entry.watchedAt);
    const group = entriesByDay.get(day);
    if (group) group.push(entry);
    else entriesByDay.set(day, [entry]);
  }

  const cancelDelete = () => setPendingDelete(null);
  const confirmDelete = () => {
    if (!pendingDelete) return;
    if (pendingDelete.type === 'all') clearHistory();
    else if (pendingDelete.type === 'day') clearHistoryDay(pendingDelete.day);
    else removeFromHistory(pendingDelete.item);
    cancelDelete();
  };

  return (
    <div className="space-y-6">
      {/* 头部 */}
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-3">
          <Clock size={24} className="text-brand-400" />
          <h2 className="text-xl font-semibold text-white/90">观看历史</h2>
        </div>
        {entries.length > 0 && (
          <button
            type="button"
            onClick={() => setPendingDelete({ type: 'all' })}
            aria-expanded={pendingDelete?.type === 'all'}
            className="flex items-center gap-1.5 px-3 py-1.5 text-xs text-zinc-500 hover:text-red-400 transition-colors"
          >
            <Trash2 size={14} />
            清空全部
          </button>
        )}
      </div>

      {pendingDelete?.type === 'all' && (
        <HistoryDeleteConfirmation
          message="确定要清空所有历史记录吗？此操作不可撤销。"
          confirmLabel="确认清空"
          onConfirm={confirmDelete}
          onCancel={cancelDelete}
        />
      )}

      {/* 统计 */}
      {entries.length > 0 && (
        <p className="text-sm text-zinc-500">共 {entries.length} 条记录（最近 {MAX_DISPLAY_COUNT} 条）</p>
      )}

      {/* 空状态 */}
      {entries.length === 0 ? (
        <div className="flex flex-col items-center justify-center py-24 text-zinc-500 gap-4">
          <div className="w-20 h-20 rounded-full bg-zinc-900 flex items-center justify-center">
            <Clock size={32} className="opacity-30" />
          </div>
          <div className="text-center">
            <p className="text-lg mb-1">暂无观看历史</p>
            <p className="text-sm text-zinc-600">开始播放视频时会自动记录</p>
          </div>
          <button
            onClick={() => navigate('/')}
            className="px-6 py-2 bg-brand-500 hover:bg-brand-600 rounded-xl text-sm font-medium transition-colors"
          >
            去首页逛逛
          </button>
        </div>
      ) : (
        <div className="space-y-8">
          {Array.from(entriesByDay, ([day, dayEntries]) => {
            const headingId = `history-day-${day ?? 'unknown'}`;
            const label = day ?? '日期未知';
            const isConfirming = pendingDelete?.type === 'day' && pendingDelete.day === day;
            return (
              <section key={headingId} aria-labelledby={headingId} className="space-y-4">
                <header className="flex items-center justify-between gap-3 border-b border-zinc-800 pb-2">
                  <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
                    <h3 id={headingId} className="text-sm font-semibold text-zinc-200 tabular-nums">
                      {day ? <time dateTime={day}>{label}</time> : label}
                    </h3>
                    <span className="text-xs text-zinc-500">{dayEntries.length} 条</span>
                  </div>
                  <button
                    type="button"
                    onClick={() => setPendingDelete({ type: 'day', day })}
                    aria-label={`删除 ${label} 的历史记录`}
                    aria-expanded={isConfirming}
                    className="flex shrink-0 items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs text-zinc-400 transition-colors hover:bg-red-500/10 hover:text-red-400 focus-visible:text-red-400"
                  >
                    <Trash2 size={14} />
                    {day ? '删除当天' : '删除此组'}
                  </button>
                </header>
                {isConfirming && (
                  <HistoryDeleteConfirmation
                    message={`确定删除「${label}」的 ${dayEntries.length} 条历史记录吗？此操作不可撤销。`}
                    confirmLabel="确认删除"
                    onConfirm={confirmDelete}
                    onCancel={cancelDelete}
                  />
                )}
                <HistoryGrid
                  entries={dayEntries}
                  pendingItem={pendingDelete?.type === 'entry' ? pendingDelete.item : undefined}
                  onRequestDelete={item => setPendingDelete({ type: 'entry', item })}
                  onConfirmDelete={confirmDelete}
                  onCancelDelete={cancelDelete}
                />
              </section>
            );
          })}
        </div>
      )}
    </div>
  );
}

function HistoryDeleteConfirmation({ message, confirmLabel, onConfirm, onCancel, compact = false }: {
  message: string;
  confirmLabel: string;
  onConfirm: () => void;
  onCancel: () => void;
  compact?: boolean;
}) {
  const buttonSize = compact ? 'px-2 py-1 text-xs' : 'px-4 py-1.5 text-sm';
  return (
    <div className={compact
      ? 'flex flex-wrap items-center justify-center gap-2 text-center'
      : 'flex flex-wrap items-center gap-3 rounded-xl border border-zinc-800 bg-zinc-900 p-4'}
    >
      <p className={compact ? 'w-full text-xs font-medium text-white/90' : 'text-sm text-zinc-400'}>{message}</p>
      <button
        type="button"
        onClick={onConfirm}
        className={`rounded-lg bg-red-500/20 ${buttonSize} text-red-400 transition-colors hover:bg-red-500/30`}
      >
        {confirmLabel}
      </button>
      <button
        type="button"
        onClick={onCancel}
        className={`rounded-lg bg-zinc-800 ${buttonSize} text-zinc-300 transition-colors hover:bg-zinc-700`}
      >
        取消
      </button>
    </div>
  );
}

function HistoryGrid({ entries, pendingItem, onRequestDelete, onConfirmDelete, onCancelDelete }: {
  entries: HistoryEntry[];
  pendingItem?: HistoryEntry['item'];
  onRequestDelete: (item: HistoryEntry['item']) => void;
  onConfirmDelete: () => void;
  onCancelDelete: () => void;
}) {
  return (
    <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6 gap-4">
      {entries.map((entry) => {
        const progress = entry.duration > 0
          ? Math.round((entry.playPosition / entry.duration) * 100)
          : 0;
        const hasWatched = entry.playPosition > 0;
        const isConfirming = pendingItem !== undefined && pendingItem.vod_id === entry.item.vod_id &&
          pendingItem.site_key === entry.item.site_key;
        const deleteLabel = isConfirming ? '取消删除' : '删除这条记录';

        return (
          <div
            key={`${entry.item.site_key}_${entry.item.vod_id}`}
            className="group relative rounded-2xl overflow-hidden glass-card transition-transform hover:scale-[1.02]"
          >
            <Link
              to={playerLink(entry.item, entry.sourceIndex, entry.episodeIndex)}
              inert={isConfirming}
              className="block cursor-pointer focus-visible:outline focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-400"
            >
              {/* 海报 */}
              <HoverPreview {...mediaPreviewProps(entry.item)} className="aspect-[2/3] bg-zinc-900/50">
                {entry.item.vod_pic ? (
                  <>
                    <img
                      src={proxyImg(entry.item.vod_pic)}
                      alt=""
                      className="absolute inset-0 w-full h-full object-cover scale-110 blur-xl opacity-30"
                      loading="lazy"
                    />
                    <img
                      src={proxyImg(entry.item.vod_pic)}
                      alt={entry.item.vod_name}
                      className="relative w-full h-full object-cover group-hover:scale-105 transition-transform duration-500 ease-out"
                      loading="lazy"
                    />
                  </>
                ) : (
                  <div className="w-full h-full flex items-center justify-center bg-gradient-to-br from-brand-500/20 to-orange-500/20">
                    <span className="text-5xl font-bold text-white/10">
                      {entry.item.vod_name?.charAt(0) || '?'}
                    </span>
                  </div>
                )}

                {/* 站点角标 */}
                <span className="absolute z-[2] top-2.5 left-2.5 max-w-[calc(100%-3.5rem)] truncate px-2 py-0.5 bg-zinc-700/40 backdrop-blur-md text-zinc-400 text-[10px] rounded-md font-medium border border-zinc-700/30">
                  {itemSiteName(entry.item)}
                </span>

                {/* 播放进度条 */}
                {hasWatched && (
                  <div className="absolute z-[2] bottom-0 inset-x-0 h-1 bg-zinc-800">
                    <div
                      className="h-full bg-brand-500 transition-all"
                      style={{ width: `${Math.min(progress, 100)}%` }}
                    />
                  </div>
                )}
              </HoverPreview>

              {/* 标题 + 进度信息 */}
              <div className="p-3">
                <h4 className="text-sm font-medium text-white/90 truncate leading-tight" title={entry.item.vod_name}>
                  {entry.item.vod_name}
                </h4>
                {entry.episodeTitle && (
                  <p className="text-[11px] text-zinc-400 mt-1 truncate" title={entry.episodeTitle}>
                    {entry.episodeTitle}
                  </p>
                )}
                {hasWatched ? (
                  <p className="text-[11px] text-brand-400/70 mt-1 truncate">
                    已看 {formatTime(entry.playPosition)}{entry.duration > 0 ? ` / ${formatTime(entry.duration)}` : ''}
                  </p>
                ) : (
                  <p className="text-[11px] text-zinc-500 mt-1 truncate">
                    {entry.item.type_name || itemSiteName(entry.item)}
                  </p>
                )}
              </div>
            </Link>
            <button
              type="button"
              onClick={isConfirming ? onCancelDelete : () => onRequestDelete(entry.item)}
              aria-label={isConfirming ? `取消删除「${entry.item.vod_name}」` : `删除「${entry.item.vod_name}」的记录`}
              aria-expanded={isConfirming}
              title={deleteLabel}
              className="absolute right-2 top-2 z-20 grid size-8 place-items-center rounded-lg border border-white/10 bg-zinc-950/75 text-zinc-200 backdrop-blur-sm transition-colors hover:border-red-400/30 hover:bg-zinc-950 hover:text-red-400 focus-visible:text-red-400"
            >
              {isConfirming ? <X size={15} /> : <Trash2 size={15} />}
            </button>
            {isConfirming && (
              <div role="group" aria-label={`删除「${entry.item.vod_name}」的记录`}
                className="absolute inset-0 z-10 grid place-items-center bg-zinc-950/85 px-2 backdrop-blur-sm">
                <HistoryDeleteConfirmation compact message="删除这条记录？" confirmLabel="确认删除"
                  onConfirm={onConfirmDelete} onCancel={onCancelDelete} />
              </div>
            )}
          </div>
        );
      })}
    </div>
  );
}

const MAX_DISPLAY_COUNT = 100;
