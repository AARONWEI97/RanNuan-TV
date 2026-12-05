import { useState, useRef, useCallback, useEffect, type CSSProperties, type ReactNode, type RefObject } from 'react';
import {
  Play, Pause, Volume2, VolumeX, Maximize2, Minimize2,
  ArrowLeft, Gauge, PictureInPicture2, RotateCcw, RotateCw, SkipForward,
  Loader2, ListVideo, X,
} from 'lucide-react';
import { useHlsPlayer } from './hlsPlayer';
import { isTauri } from '@tauri-apps/api/core';
import { setTrayPlayback, useTrayEvent } from '../../utils/tray';
import './video-player.css';

interface Props {
  src: string;
  title?: string;
  poster?: string;
  episodes?: { title: string; url: string; index?: number }[];
  currentEpisodeIndex?: number;
  fullscreenTarget: RefObject<HTMLDivElement | null>;
  playbackOptions?: (onSelect: () => void) => ReactNode;
  playbackOptionsTitle: string;
  errorOverlay?: ReactNode;
  savedPosition?: number; // 上次播放位置（秒）
  onBack?: () => void;
  onEpisodeChange?: (index: number) => void;
  onError?: (message: string) => void;
  onTimeUpdate?: (time: number, duration: number) => void;
}

const SPEEDS = [0.5, 0.75, 1, 1.25, 1.5, 2];
const VOLUME_SPARKS = [[8, 58], [18, 38], [28, 62], [39, 43], [50, 59], [61, 37], [71, 63], [82, 44], [92, 56]];

export default function VideoPlayer({
  src, title, poster, episodes, currentEpisodeIndex = 0, fullscreenTarget,
  playbackOptions, playbackOptionsTitle, errorOverlay,
  savedPosition = 0, onBack, onEpisodeChange,
  onError, onTimeUpdate,
}: Props) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const containerRef = useRef<HTMLDivElement | null>(null);

  // --- State ---
  const [playing, setPlaying] = useState(false);
  const [loading, setLoading] = useState(true);
  const [seeking, setSeeking] = useState(false);
  const [muted, setMuted] = useState(false);
  const [volume, setVolume] = useState(() => {
    try { return parseFloat(localStorage.getItem('player-volume') || '1'); } catch { return 1; }
  });
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [buffered, setBuffered] = useState(0);
  const [showControls, setShowControls] = useState(true);
  const [lingerVolumeValue, setLingerVolumeValue] = useState(false);
  const [showSpeedMenu, setShowSpeedMenu] = useState(false);
  const [showEpisodeDrawer, setShowEpisodeDrawer] = useState(false);
  const [speed, setSpeed] = useState(() => {
    try { return parseFloat(localStorage.getItem('player-speed') || '1'); } catch { return 1; }
  });
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [hoverTime, setHoverTime] = useState<number | null>(null);
  const [hoverX, setHoverX] = useState(0);

  const [skipFeedback, setSkipFeedback] = useState<{ delta: number } | null>(null);
  const hideTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const volumeValueTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const speedMenuTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const skipTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const lastClickRef = useRef(0);
  const clickTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const resumeTargetRef = useRef(savedPosition);
  const resumeReadyRef = useRef(savedPosition <= 0);

  // --- HLS Player ---
  useHlsPlayer({ videoRef: videoRef as React.RefObject<HTMLVideoElement>, src, autoPlay: true, onError });

  // --- 断点续播（静默 seek 到上次位置） ---
  useEffect(() => {
    const v = videoRef.current;
    const target = resumeTargetRef.current;
    if (!v || target <= 0) {
      resumeReadyRef.current = true;
      return;
    }

    resumeReadyRef.current = false;
    const applyResumePosition = () => {
      if (resumeReadyRef.current || v.readyState < HTMLMediaElement.HAVE_METADATA) return;
      if (Number.isFinite(v.duration) && v.duration <= 0) return;

      const maxPosition = Number.isFinite(v.duration)
        ? Math.max(0, v.duration - 0.5)
        : target;
      const resumePosition = Math.min(target, maxPosition);
      if (resumePosition <= 0) return;

      try {
        v.currentTime = resumePosition;
        setCurrentTime(resumePosition);
        resumeReadyRef.current = true;
      } catch {
        // 某些流在 loadedmetadata 时尚不可 seek，等待 canplay/durationchange 重试。
      }
    };

    applyResumePosition();
    v.addEventListener('loadedmetadata', applyResumePosition);
    v.addEventListener('durationchange', applyResumePosition);
    v.addEventListener('canplay', applyResumePosition);
    return () => {
      v.removeEventListener('loadedmetadata', applyResumePosition);
      v.removeEventListener('durationchange', applyResumePosition);
      v.removeEventListener('canplay', applyResumePosition);
    };
  }, [src]);

  // --- 音量/倍速持久化 ---
  useEffect(() => { try { localStorage.setItem('player-volume', String(volume)); } catch {} }, [volume]);
  useEffect(() => { try { localStorage.setItem('player-speed', String(speed)); } catch {} }, [speed]);

  const cancelVolumeLinger = () => {
    if (volumeValueTimer.current !== null) clearTimeout(volumeValueTimer.current);
    volumeValueTimer.current = null;
    setLingerVolumeValue(false);
  };

  const keepVolumeValueBriefly = () => {
    if (volumeValueTimer.current !== null) clearTimeout(volumeValueTimer.current);
    setLingerVolumeValue(true);
    volumeValueTimer.current = setTimeout(() => {
      volumeValueTimer.current = null;
      setLingerVolumeValue(false);
    }, 1500);
  };

  useEffect(() => () => {
    if (volumeValueTimer.current !== null) clearTimeout(volumeValueTimer.current);
  }, []);

  // --- 同步视频属性 ---
  useEffect(() => {
    if (videoRef.current) {
      videoRef.current.volume = volume;
      videoRef.current.muted = muted;
      videoRef.current.playbackRate = speed;
    }
  }, [volume, muted, speed]);

  // --- 跳过反馈 ---
  const showSkipFeedback = (delta: number) => {
    setSkipFeedback({ delta });
    if (skipTimer.current) clearTimeout(skipTimer.current);
    skipTimer.current = setTimeout(() => setSkipFeedback(null), 800);
  };

  // --- 键盘快捷键 ---
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const el = document.activeElement;
      if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT')) return;
      if (e.key === ' ' && el?.closest('button, a[href]')) return;
      if (el?.closest('[data-player-scroll]') && (e.key === ' ' || e.key === 'ArrowUp' || e.key === 'ArrowDown')) return;
      const v = videoRef.current;
      if (!v) return;
      switch (e.key) {
        case ' ': case 'k': e.preventDefault(); togglePlay(); break;
        case 'ArrowLeft': case 'j': e.preventDefault(); seekBy(-10, true); break;
        case 'ArrowRight': case 'l': e.preventDefault(); seekBy(10, true); break;
        case 'ArrowUp': e.preventDefault(); setVolume(vol => Math.min(1, vol + 0.05)); break;
        case 'ArrowDown': e.preventDefault(); setVolume(vol => Math.max(0, vol - 0.05)); break;
        case 'f': e.preventDefault(); toggleFullscreen(); break;
        case 'm': e.preventDefault(); setMuted(m => !m); break;
        case 'p': e.preventDefault(); togglePiP(); break;
        case 'n': e.preventDefault(); nextEpisode(); break;
      }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  // --- 全屏 ---
  useEffect(() => {
    const target = fullscreenTarget.current;
    setIsFullscreen(document.fullscreenElement === target && target !== null);
    const onFS = () => {
      const isFS = document.fullscreenElement === target && target !== null;
      setIsFullscreen(isFS);
      if (!isFS) {
        // 退出全屏后强制重绘，修复 Android WebView 黑屏问题
        requestAnimationFrame(() => {
          const el = containerRef.current;
          if (el) {
            el.style.display = 'none';
            void el.offsetHeight; // force reflow
            el.style.display = '';
          }
        });
      }
    };
    document.addEventListener('fullscreenchange', onFS);
    return () => document.removeEventListener('fullscreenchange', onFS);
  }, [fullscreenTarget]);

  // --- 下一集连播 ---
  const nextEpisode = useCallback(() => {
    if (episodes && currentEpisodeIndex < episodes.length - 1) {
      onEpisodeChange?.(currentEpisodeIndex + 1);
    }
  }, [episodes, currentEpisodeIndex, onEpisodeChange]);

  useEffect(() => {
    const v = videoRef.current;
    if (!v) return;
    v.addEventListener('ended', nextEpisode);
    return () => v.removeEventListener('ended', nextEpisode);
  }, [nextEpisode]);

  // --- 时间更新 ---
  const onTimeUpdateHandler = useCallback(() => {
    const v = videoRef.current;
    if (v) {
      setCurrentTime(v.currentTime);
      setDuration(v.duration || 0);
      if (v.buffered.length > 0) setBuffered(v.buffered.end(v.buffered.length - 1));
      if (resumeReadyRef.current) {
        onTimeUpdate?.(v.currentTime, v.duration || 0);
      }
    }
  }, [onTimeUpdate]);

  // --- 播放控制 ---
  const togglePlay = () => {
    const v = videoRef.current;
    if (!v) return;
    if (v.paused) v.play().catch(() => {}); else v.pause();
  };

  const seekBy = (delta: number, showFeedback = false) => {
    const v = videoRef.current;
    if (!v) return;
    v.currentTime = Math.max(0, Math.min(v.duration || 0, v.currentTime + delta));
    if (showFeedback) showSkipFeedback(delta);
  };

  const seek = (e: React.MouseEvent<HTMLDivElement>) => {
    const v = videoRef.current;
    if (!v || !duration) return;
    const rect = e.currentTarget.getBoundingClientRect();
    v.currentTime = ((e.clientX - rect.left) / rect.width) * duration;
  };

  const handleProgressHover = (e: React.MouseEvent<HTMLDivElement>) => {
    if (!duration) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const ratio = (e.clientX - rect.left) / rect.width;
    setHoverTime(ratio * duration);
    setHoverX(e.clientX - rect.left);
  };

  const handleProgressLeave = () => setHoverTime(null);

  // 触摸拖动进度条
  const handleProgressTouchMove = (e: React.TouchEvent<HTMLDivElement>) => {
    const v = videoRef.current;
    if (!v || !duration) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const clientX = e.touches[0].clientX;
    v.currentTime = Math.max(0, Math.min(duration, ((clientX - rect.left) / rect.width) * duration));
    setHoverTime(null);
  };

  // --- 双击全屏 / 单击播放暂停 ---
  const handleVideoClick = (_e: React.MouseEvent) => {
    const now = Date.now();
    const elapsed = now - lastClickRef.current;
    if (elapsed < 300) {
      if (clickTimerRef.current) clearTimeout(clickTimerRef.current);
      toggleFullscreen();
    } else {
      lastClickRef.current = now;
      clickTimerRef.current = setTimeout(() => {
        if (Date.now() - lastClickRef.current >= 300) togglePlay();
      }, 300);
    }
  };

  const toggleFullscreen = () => {
    const el = fullscreenTarget.current;
    if (!el) return;
    if (document.fullscreenElement) document.exitFullscreen();
    else el.requestFullscreen().catch(() => {});
  };

  const togglePiP = async () => {
    const v = videoRef.current;
    if (!v) return;
    try {
      if (document.pictureInPictureElement) await document.exitPictureInPicture();
      else await v.requestPictureInPicture();
    } catch {}
  };

  const formatTime = (s: number) => {
    if (!isFinite(s) || s < 0) return '0:00';
    const h = Math.floor(s / 3600);
    const m = Math.floor((s % 3600) / 60);
    const sec = Math.floor(s % 60);
    if (h > 0) return `${h}:${m.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}`;
    return `${m}:${sec.toString().padStart(2, '0')}`;
  };

  const playingRef = useRef(playing);
  const showSpeedMenuRef = useRef(showSpeedMenu);
  playingRef.current = playing;
  showSpeedMenuRef.current = showSpeedMenu;

  // --- 自动隐藏控制栏 ---
  const resetHideTimer = useCallback(() => {
    if (hideTimer.current) clearTimeout(hideTimer.current);
    setShowControls(true);
    if (playingRef.current) {
      hideTimer.current = setTimeout(() => {
        if (!showSpeedMenuRef.current) setShowControls(false);
      }, 4000);
    }
  }, []);

  const resetHideTimerRef = useRef(resetHideTimer);
  resetHideTimerRef.current = resetHideTimer;

  // --- 全屏/容器 mousemove：React onMouseMove 在全屏下不可靠，改用原生监听 + capture ---
  useEffect(() => {
    const el = containerRef.current;
    if (!el) return;
    const onMove = () => resetHideTimerRef.current();
    el.addEventListener('mousemove', onMove, { capture: true });
    return () => el.removeEventListener('mousemove', onMove, { capture: true });
  }, []);

  useEffect(() => {
    if (!isFullscreen) return;
    setShowControls(true);
    const onMove = () => resetHideTimerRef.current();
    document.addEventListener('mousemove', onMove, { capture: true });
    return () => document.removeEventListener('mousemove', onMove, { capture: true });
  }, [isFullscreen]);

  const currentEp = episodes?.[currentEpisodeIndex];
  const hasPrev = episodes && currentEpisodeIndex > 0;
  const hasNext = episodes && currentEpisodeIndex < episodes.length - 1;
  const trayPosition = Math.floor(currentTime);
  const trayDuration = Number.isFinite(duration) ? Math.floor(duration) : 0;
  const hasPlaybackError = Boolean(errorOverlay);
  const volumePercent = muted ? 0 : Math.round(volume * 100);
  const playLabel = playing ? '暂停 (空格)' : '播放 (空格)';
  const muteLabel = muted ? '取消静音 (M)' : '静音 (M)';
  const fullscreenLabel = isFullscreen ? '退出全屏 (F)' : '全屏 (F)';

  useTrayEvent('tray:playback-action', action => {
    if (hasPlaybackError) return;
    if (action === 'next') nextEpisode();
    else togglePlay();
  });

  useEffect(() => {
    if (!isTauri()) return;
    return () => setTrayPlayback(null);
  }, []);

  useEffect(() => {
    if (!isTauri()) return;
    setTrayPlayback(src && !hasPlaybackError ? {
      title: title || '当前播放',
      episodeTitle: currentEp?.title,
      poster,
      position: trayPosition,
      duration: trayDuration,
      playing,
      hasNext: Boolean(hasNext),
    } : null);
  }, [src, title, currentEp?.title, poster, trayPosition, trayDuration, playing, hasNext, hasPlaybackError]);

  const playedPercent = duration > 0 ? Math.min(Math.max((currentTime / duration) * 100, 0), 100) : 0;
  const bufferedPercent = duration > 0 ? Math.min(Math.max((buffered / duration) * 100, 0), 100) : 0;
  const thumbPercent = Math.min(Math.max(playedPercent, 1), 99);

  useEffect(() => {
    if (!isFullscreen) setShowEpisodeDrawer(false);
  }, [isFullscreen]);

  // ================================================================
  // 渲染
  // ================================================================
  return (
    <div
      ref={containerRef}
      className="video-player relative w-full h-full overflow-clip bg-black select-none"
      onMouseLeave={() => { if (playing && !showSpeedMenu && !isFullscreen) setShowControls(false); }}
    >
      <video
        ref={videoRef}
        className="w-full h-full object-contain"
        onPlay={() => { setPlaying(true); setLoading(false); }}
        onPause={() => setPlaying(false)}
        onWaiting={() => setLoading(true)}
        onCanPlay={() => setLoading(false)}
        onSeeking={() => setSeeking(true)}
        onSeeked={() => setSeeking(false)}
        onTimeUpdate={onTimeUpdateHandler}
        onLoadedMetadata={onTimeUpdateHandler}
        playsInline
        crossOrigin="anonymous"
      />

      {/* 触摸/鼠标捕获层 */}
      <div
        className="absolute inset-0 z-[5]"
        onMouseMove={resetHideTimer}
        onTouchStart={() => resetHideTimer()}
        onClick={handleVideoClick}
        aria-hidden
      />

      {/* ====== 中央加载指示 ====== */}
      {loading && playing && (
        <div className="absolute inset-0 flex items-center justify-center pointer-events-none z-20">
          <div className="relative">
            <Loader2 size={52} className="text-brand-400 animate-spin" />
            <div className="absolute inset-0 rounded-full blur-xl bg-brand-500/20 animate-pulse" />
          </div>
        </div>
      )}

      {/* ====== 快进/快退视觉反馈 ====== */}
      {skipFeedback && (
        <div
          className={`absolute z-30 flex items-center gap-2 pointer-events-none transition-opacity duration-200 ${skipFeedback ? 'opacity-100' : 'opacity-0'}`}
          style={{ top: '50%', left: skipFeedback.delta > 0 ? '60%' : '30%', transform: 'translate(-50%, -50%)' }}
        >
          {skipFeedback.delta > 0 ? (
            <RotateCw size={40} className="player-skip-feedback text-white drop-shadow-lg" />
          ) : (
            <RotateCcw size={40} className="player-skip-feedback text-white drop-shadow-lg" />
          )}
          <span className="text-white text-xl font-bold drop-shadow-lg tabular-nums">
            {skipFeedback.delta > 0 ? '+' : ''}{skipFeedback.delta}s
          </span>
        </div>
      )}

      {/* ====== 左上返回按钮（窗口播放时常显） ====== */}
      {onBack && !isFullscreen && (
        <button type="button" onClick={onBack} title="返回" aria-label="返回"
          className="player-control player-control--back absolute top-4 left-4 z-20">
          <ArrowLeft />
        </button>
      )}

      {/* ====== 顶部栏（仅全屏时显示） ====== */}
      <div className={`absolute top-0 left-0 right-0 p-4 z-10 transition-all duration-300 ${showControls && isFullscreen ? 'opacity-100 translate-y-0' : 'opacity-0 -translate-y-4 pointer-events-none'}`}>
        <div className="absolute inset-0 bg-gradient-to-b from-black/90 via-black/50 to-transparent" />
        <div className="relative">
          {title && <p className="text-white/90 font-medium truncate text-sm">{title}</p>}
          {currentEp && (
            <p className="text-white/40 text-xs truncate mt-0.5">{currentEp.title}</p>
          )}
        </div>
      </div>

      {/* ====== 全屏选集抽屉 ====== */}
      {errorOverlay}

      {isFullscreen && playbackOptions && (
        <div className={`absolute inset-0 z-40 transition-all duration-300 ${showEpisodeDrawer ? 'pointer-events-auto' : 'pointer-events-none'}`}>
          <div
            className={`absolute inset-0 bg-black/45 backdrop-blur-[2px] transition-opacity duration-300 ${showEpisodeDrawer ? 'opacity-100' : 'opacity-0'}`}
            onClick={() => setShowEpisodeDrawer(false)}
          />
          <aside inert={!showEpisodeDrawer} className={`absolute right-0 top-0 h-full w-[360px] max-w-[86vw] bg-zinc-950/92 backdrop-blur-2xl border-l border-white/10 shadow-2xl shadow-black/60 transition-transform duration-300 ease-out ${showEpisodeDrawer ? 'translate-x-0' : 'translate-x-full'}`}>
            <div className="flex h-full flex-col">
              <div className="flex items-center justify-between px-5 py-4 border-b border-white/[0.08]">
                <div className="min-w-0">
                  <p className="text-white text-sm font-medium">{playbackOptionsTitle}</p>
                  <p className="text-white/55 text-xs truncate mt-0.5" title={currentEp?.title}>
                    {[title || '当前播放', currentEp?.title].filter(Boolean).join(' · ')}
                  </p>
                </div>
                <button
                  type="button" onClick={() => setShowEpisodeDrawer(false)}
                  className="player-control"
                  title="关闭" aria-label="关闭"
                >
                  <X />
                </button>
              </div>

              {showEpisodeDrawer && (
                <div data-player-scroll tabIndex={0} role="region" aria-label={playbackOptionsTitle}
                  className="flex-1 min-h-0 overflow-y-auto custom-scrollbar p-4">
                  {playbackOptions(() => setShowEpisodeDrawer(false))}
                </div>
              )}
            </div>
          </aside>
        </div>
      )}

      {/* ====== 底部控制栏 ====== */}
      <div
        className={`player-controls absolute bottom-0 left-0 right-0 z-10 transition-all duration-300 ${showControls ? 'opacity-100 translate-y-0' : 'opacity-0 translate-y-4 pointer-events-none'}`}
        data-show-volume-value={lingerVolumeValue ? '' : undefined}
        onMouseMove={resetHideTimer}
        onTouchStart={resetHideTimer}
      >
        <div className="absolute inset-0 bg-gradient-to-t from-black/95 via-black/60 to-transparent" />

        {/* 进度条 */}
        <div className="relative px-4 pt-2 pb-1 cursor-pointer group/progress"
          onClick={seek} onMouseMove={handleProgressHover} onMouseLeave={handleProgressLeave}
          onTouchStart={handleProgressTouchMove} onTouchMove={handleProgressTouchMove}
        >
          {hoverTime !== null && (
            <div className="absolute -top-8 bg-zinc-900/95 text-white text-xs px-2 py-1 rounded-lg shadow-xl border border-zinc-700/50 whitespace-nowrap"
              style={{ left: `${Math.min(Math.max((hoverX / containerRef.current!.offsetWidth) * 100, 2), 98)}%`, transform: 'translateX(-50%)' }}
            >
              {formatTime(hoverTime)}
            </div>
          )}
          <div className="relative h-8">
            <div className="absolute left-0 right-0 top-1/2 h-1 -translate-y-1/2 rounded-full bg-white/15 transition-[height] duration-150 group-hover/progress:h-2.5">
              <div className="absolute inset-0 overflow-hidden rounded-full">
                <div
                  className="absolute left-0 top-0 h-full rounded-full bg-white/10"
                  style={{ width: `${bufferedPercent}%` }}
                />
                <div
                  className="absolute left-0 top-0 h-full rounded-full bg-brand-500 transition-[width] duration-100"
                  style={{ width: `${playedPercent}%` }}
                />
              </div>
            </div>
            <img
              src="/thumb_logo.png"
              alt=""
              className="absolute top-1/2 h-6 w-6 -translate-x-1/2 -translate-y-1/2 rounded-full object-cover shadow-lg shadow-black/50 transition-all duration-150 group-hover/progress:h-7 group-hover/progress:w-7 group-hover/progress:shadow-brand-500/30"
              style={{ left: `${thumbPercent}%` }}
              draggable={false}
            />
          </div>
        </div>

        {/* 按钮栏 */}
        <div className="player-toolbar">
          <div className="player-toolbar-group">
            <button type="button" onClick={() => seekBy(-10, true)} className="player-control"
              title="后退 10 秒 (←)" aria-label="后退 10 秒 (←)"
            >
              <span className="player-seek-icon" aria-hidden="true"><RotateCcw /><span>10</span></span>
            </button>
            <button type="button" onClick={togglePlay} className="player-control player-control--primary"
              title={playLabel} aria-label={playLabel}
            >
              {playing ? <Pause fill="currentColor" /> : <Play fill="currentColor" className="player-play-glyph" />}
            </button>
            <button type="button" onClick={() => seekBy(10, true)} className="player-control"
              title="前进 10 秒 (→)" aria-label="前进 10 秒 (→)"
            >
              <span className="player-seek-icon" aria-hidden="true"><RotateCw /><span>10</span></span>
            </button>
            {hasNext && (
              <button type="button" onClick={nextEpisode} className="player-control" title="下一集 (N)" aria-label="下一集 (N)">
                <SkipForward fill="currentColor" />
              </button>
            )}
            <div className="player-volume">
              <button type="button" onClick={() => setMuted(m => !m)}
                className="player-control" aria-label={muteLabel}
                onMouseEnter={cancelVolumeLinger} onMouseLeave={keepVolumeValueBriefly}>
                {volumePercent === 0 ? <VolumeX /> : <Volume2 />}
              </button>
              <div className="player-volume-range" data-volume-max={volume === 1 && !muted ? '' : undefined}
                style={{ '--volume-fill': `${volumePercent}%` } as CSSProperties}>
                <span className="player-volume-track" aria-hidden="true">
                  <span className="player-volume-fill">
                    {VOLUME_SPARKS.map(([x, y], i) => (
                      <span key={x} className="player-volume-spark"
                        style={{ left: `${x}%`, top: `${y}%`, '--spark-phase': `${i * -190}ms` } as CSSProperties} />
                    ))}
                  </span>
                </span>
                <input type="range" min="0" max="100" step="5" aria-label="音量" aria-valuetext={`${volumePercent}%`}
                  value={volumePercent} className="player-volume-slider"
                  onChange={e => { setVolume(e.currentTarget.valueAsNumber / 100); setMuted(false); }}
                  onPointerUp={keepVolumeValueBriefly}
                />
                <span className="player-volume-thumb-path" aria-hidden="true">
                  <span className="player-volume-value">{volumePercent}%</span>
                </span>
              </div>
            </div>
          </div>

          <span className="player-time text-white/75 text-xs tabular-nums whitespace-nowrap">
            {formatTime(currentTime)}
            <span className="text-white/35 mx-1">/</span>
            {formatTime(duration)}
          </span>

          <div className="player-toolbar-group player-toolbar-actions">
            {episodes && episodes.length > 1 && (
              <span className="player-episode-count text-white/55 text-xs tabular-nums">{currentEpisodeIndex + 1}/{episodes.length}</span>
            )}
            {isFullscreen && playbackOptions && (
              <button type="button" onClick={() => { setShowEpisodeDrawer(true); setShowControls(true); }}
                className="player-control" title={playbackOptionsTitle} aria-label={playbackOptionsTitle} aria-expanded={showEpisodeDrawer}
              >
                <ListVideo />
              </button>
            )}

            {/* 倍速 */}
            <div className="relative">
              <button type="button" onClick={() => {
                setShowSpeedMenu(v => !v);
                if (speedMenuTimer.current) clearTimeout(speedMenuTimer.current);
              }}
                onMouseEnter={() => { if (speedMenuTimer.current) clearTimeout(speedMenuTimer.current); }}
                onMouseLeave={() => { speedMenuTimer.current = setTimeout(() => setShowSpeedMenu(false), 2000); }}
                className="player-control player-control--speed"
                title="倍速" aria-label={`倍速 ${speed}x`} aria-expanded={showSpeedMenu}
              >
                <Gauge />{speed}x
              </button>
              {showSpeedMenu && (
                <div className="absolute bottom-full right-0 mb-2 bg-zinc-950/95 backdrop-blur-2xl border border-zinc-700/50 rounded-xl overflow-hidden shadow-2xl"
                  onMouseEnter={() => { if (speedMenuTimer.current) clearTimeout(speedMenuTimer.current); }}
                  onMouseLeave={() => { speedMenuTimer.current = setTimeout(() => setShowSpeedMenu(false), 2000); }}
                >
                  {SPEEDS.map(s => (
                    <button key={s} type="button"
                      onClick={() => { setSpeed(s); setShowSpeedMenu(false); }}
                      className={`w-full text-left whitespace-nowrap px-4 py-2.5 text-sm hover:bg-white/5 transition-colors ${s === speed ? 'text-brand-400 font-semibold bg-brand-500/10' : 'text-white/70'}`}
                    >
                      {s}x {s === 1 ? '(默认)' : ''}
                    </button>
                  ))}
                </div>
              )}
            </div>

            <button type="button" onClick={togglePiP}
              className="player-control" title="画中画 (P)" aria-label="画中画 (P)"
            >
              <PictureInPicture2 />
            </button>

            <button type="button" onClick={toggleFullscreen} className="player-control player-control--fullscreen"
              title={fullscreenLabel} aria-label={fullscreenLabel}
            >
              {isFullscreen ? <Minimize2 /> : <Maximize2 />}
            </button>
          </div>
        </div>
      </div>

    </div>
  );
}
