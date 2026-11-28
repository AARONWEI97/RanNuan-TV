import { useEffect, useRef, useState, type FormEvent } from 'react';
import { invoke, isTauri } from '@tauri-apps/api/core';
import {
  ArrowUpRight, ChevronRight, Clapperboard, History, LoaderCircle, Monitor,
  Pause, Play, Power, Search, SkipForward, X,
} from 'lucide-react';
import { searchMediaStream, type MediaItem } from 'shared';
import { proxyImg } from '../../utils/imageProxy';
import { detailLink } from '../../utils/navigate';
import {
  sendTrayEvent, useTrayEvent, type TrayPlayback, type TrayRecent,
} from '../../utils/tray';
import './tray.css';

const MAX_RESULTS = 3;

function previewResults(items: MediaItem[]) {
  const results = new Map<string, MediaItem>();
  for (const item of items) {
    const key = detailLink(item);
    if (!results.has(key)) results.set(key, item);
    if (results.size === MAX_RESULTS) break;
  }
  return Array.from(results.values());
}

function formatPosition(seconds: number) {
  const whole = Number.isFinite(seconds) && seconds > 0 ? Math.floor(seconds) : 0;
  const minutes = Math.floor(whole / 60);
  return `${minutes}:${String(whole % 60).padStart(2, '0')}`;
}

function requestSnapshot() {
  void sendTrayEvent('main', 'tray:request-snapshot', null).catch(console.error);
}

function ResultPoster({ url }: { url?: string }) {
  const [failed, setFailed] = useState(false);
  return (
    <span className="tray-result-poster" aria-hidden="true">
      {url && !failed ? (
        <img src={proxyImg(url)} alt="" onError={() => setFailed(true)} />
      ) : (
        <Clapperboard size={14} />
      )}
    </span>
  );
}

export default function TrayPanel() {
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<MediaItem[]>([]);
  const [searchStatus, setSearchStatus] = useState<'idle' | 'loading' | 'done' | 'error'>('idle');
  const [snapshot, setSnapshot] = useState<{ playback: TrayPlayback | null; recent: TrayRecent | null }>({
    playback: null, recent: null,
  });
  const [actionFailed, setActionFailed] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);
  const activeSearch = useRef<AbortController | null>(null);
  useTrayEvent('tray:snapshot', setSnapshot, requestSnapshot);

  const clearSearch = () => {
    activeSearch.current?.abort();
    activeSearch.current = null;
    setKeyword('');
    setQuery('');
    setResults([]);
    setSearchStatus('idle');
    inputRef.current?.focus();
  };

  const windowAction = (action: 'hide' | 'showMain' | 'toggleMain' | 'quit') =>
    isTauri() ? invoke('tray_window', { action }) : Promise.resolve();

  const run = (action: Promise<unknown>) => {
    setActionFailed(false);
    void action.catch(error => {
      console.error(error);
      setActionFailed(true);
    });
  };

  useEffect(() => {
    const focus = () => {
      requestSnapshot();
      inputRef.current?.focus();
    };
    const blur = () => {
      if (activeSearch.current) {
        activeSearch.current.abort();
        activeSearch.current = null;
        setQuery('');
        setResults([]);
        setSearchStatus('idle');
      }
      setActionFailed(false);
    };
    const escape = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !event.isComposing) {
        event.preventDefault();
        void windowAction('hide').catch(console.error);
      }
    };
    window.addEventListener('focus', focus);
    window.addEventListener('blur', blur);
    window.addEventListener('keydown', escape);
    return () => {
      activeSearch.current?.abort();
      window.removeEventListener('focus', focus);
      window.removeEventListener('blur', blur);
      window.removeEventListener('keydown', escape);
    };
  }, []);

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const text = keyword.trim();
    if (!text) return;
    activeSearch.current?.abort();
    const controller = new AbortController();
    activeSearch.current = controller;
    let merged = false;
    setQuery(text);
    setResults([]);
    setSearchStatus('loading');
    try {
      await searchMediaStream(
        text,
        items => {
          if (!merged && !controller.signal.aborted) {
            setResults(previous => previewResults([...previous, ...items]));
          }
        },
        () => {},
        controller.signal,
        items => {
          if (controller.signal.aborted) return;
          merged = true;
          setResults(previewResults(items));
        },
      );
      if (!controller.signal.aborted) setSearchStatus('done');
    } catch {
      if (!controller.signal.aborted) setSearchStatus('error');
    } finally {
      if (activeSearch.current === controller) activeSearch.current = null;
    }
  };

  const open = (path: string) => {
    if (!isTauri()) {
      window.location.assign(path);
      return;
    }
    run(sendTrayEvent('main', 'tray:navigate', path).then(() => windowAction('showMain')));
  };

  const { playback, recent } = snapshot;
  const media = playback ?? recent;
  const showProgress = Boolean(media && Number.isFinite(media.duration) && media.duration > 0);
  const progress = showProgress && media
    ? Math.min(100, Math.max(0, (media.position / media.duration) * 100))
    : 0;

  return (
    <main className="tray-panel" aria-label="冉暖TV 托盘">
      <header className="tray-header">
        <img src="/icon.png" alt="" className="tray-logo" />
        <h1>冉暖TV</h1>
        <button type="button" className="tray-icon-button tray-close" title="收起面板" aria-label="收起面板"
          onClick={() => run(windowAction('hide'))}>
          <X size={16} />
        </button>
      </header>

      <form className="tray-search" role="search" onSubmit={submit}>
        <Search size={16} aria-hidden="true" />
        <input ref={inputRef} value={keyword} onChange={event => setKeyword(event.target.value)}
          aria-label="快速搜索" placeholder="搜索影片或演员" maxLength={100} autoComplete="off" />
        {keyword && (
          <button className="tray-icon-button" type="button" title="清空搜索" aria-label="清空搜索" onClick={clearSearch}>
            <X size={14} />
          </button>
        )}
        <button className="tray-search-button" type="submit" disabled={!keyword.trim()}>搜索</button>
      </form>

      {query ? (
        <section className="tray-content tray-results" aria-label="搜索结果">
          <p className="tray-section-label" role="status">
            {searchStatus === 'loading' && <LoaderCircle size={13} className="animate-spin" />}
            {searchStatus === 'loading' ? '正在搜索' : searchStatus === 'error' ? '搜索暂时失败' : '搜索结果'}
          </p>
          <div className="tray-result-list">
            {results.map(item => (
              <button className="tray-result" type="button" key={detailLink(item)} onClick={() => open(detailLink(item))}>
                <ResultPoster key={item.vod_pic} url={item.vod_pic} />
                <span className="tray-result-copy">
                  <strong title={item.vod_name}>{item.vod_name}</strong>
                  <small>{[item.vod_year, item.type_name, item.vod_remarks].filter(Boolean).join(' · ') || item.site_name}</small>
                </span>
                <ChevronRight size={14} aria-hidden="true" />
              </button>
            ))}
          </div>
          {searchStatus === 'done' && results.length === 0 && <p className="tray-no-results">没有找到相关影片</p>}
          <button className="tray-full-search" type="button"
            onClick={() => open(`/search?${new URLSearchParams({ wd: query })}`)}>
            完整搜索结果 <ArrowUpRight size={14} />
          </button>
        </section>
      ) : (
        <section className="tray-content tray-media" aria-label={playback ? '当前播放' : '继续观看'}>
          {media ? (
            <>
              {media.poster && (
                <img key={media.poster} className="tray-media-backdrop" src={proxyImg(media.poster)}
                  alt="" onError={event => { event.currentTarget.hidden = true; }} />
              )}
              <p className="tray-section-label">
                <span className={`tray-status-dot${playback?.playing ? ' is-playing' : ''}`} aria-hidden="true" />
                {playback ? (playback.playing ? '正在播放' : '已暂停') : '上次观看'}
              </p>
              <h2 title={media.title}>{media.title}</h2>
              {media.episodeTitle && <p className="tray-episode" title={media.episodeTitle}>{media.episodeTitle}</p>}
              {showProgress && (
                <div className="tray-progress">
                  <progress value={progress} max={100} aria-label="播放进度" />
                  <span>{formatPosition(media.position)} / {formatPosition(media.duration)}</span>
                </div>
              )}
              <div className="tray-controls">
                {playback ? (
                  <>
                    <button type="button" className="tray-primary" onClick={() => run(sendTrayEvent('main', 'tray:playback-action', 'toggle'))}>
                      {playback.playing ? <Pause size={15} /> : <Play size={15} />}
                      {playback.playing ? '暂停' : '播放'}
                    </button>
                    {playback.hasNext && (
                      <button type="button" className="tray-secondary" onClick={() => run(sendTrayEvent('main', 'tray:playback-action', 'next'))}>
                        <SkipForward size={15} /> 下一集
                      </button>
                    )}
                  </>
                ) : recent && (
                  <button type="button" className="tray-primary" onClick={() => open(recent.path)}>
                    <Play size={15} /> 继续观看
                  </button>
                )}
              </div>
            </>
          ) : (
            <div className="tray-empty">
              <Clapperboard size={24} aria-hidden="true" />
              <p>暂无观看记录</p>
            </div>
          )}
        </section>
      )}

      {actionFailed && <p className="tray-action-error" role="alert">操作失败，请重试</p>}
      <footer className="tray-footer">
        <button type="button" onClick={() => open('/history')}><History size={15} />历史</button>
        <button type="button" onClick={() => run(windowAction('toggleMain'))}><Monitor size={15} />主窗口</button>
        <button type="button" className="tray-quit" onClick={() => run(windowAction('quit'))}><Power size={15} />退出</button>
      </footer>
    </main>
  );
}
