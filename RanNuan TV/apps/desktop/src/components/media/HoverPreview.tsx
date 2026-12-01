import { useEffect, useRef, useState, type ReactNode } from 'react';
import { VolumeX } from 'lucide-react';
import { findDoubanPreview, getDoubanPreview, type DoubanPreview, type MediaItem } from 'shared';
import { proxyImg } from '../../utils/imageProxy';
import { stripHtml } from '../../utils/text';
import MutedPreviewVideo from './MutedPreviewVideo';
import './hover-preview.css';

interface Props {
  title: string;
  year?: string;
  doubanId?: string | number;
  cover?: string;
  description?: string;
  metadata?: string;
  className?: string;
  posterOnly?: boolean;
  compact?: boolean;
  children: ReactNode;
}

let stopCurrentPreview: (() => void) | undefined;

export function mediaPreviewProps(item: MediaItem) {
  return {
    title: item.vod_name,
    doubanId: item.vod_douban_id,
    year: item.vod_year,
    cover: item.vod_pic,
    description: item.vod_content,
    metadata: [item.vod_year, item.type_name, item.vod_area].filter(Boolean).join(' · '),
  };
}

export default function HoverPreview({
  title, year, doubanId, cover, description, metadata, className = '', posterOnly, compact, children,
}: Props) {
  const element = useRef<HTMLDivElement>(null);
  const timer = useRef<number | undefined>(undefined);
  const stop = useRef<() => void>(() => {});
  const [active, setActive] = useState(false);
  const [preview, setPreview] = useState<DoubanPreview | null>(null);
  const [playing, setPlaying] = useState(false);
  const [videoDone, setVideoDone] = useState(false);

  useEffect(() => () => stop.current(), []);

  useEffect(() => {
    if (!active) return;
    const node = element.current;
    const motion = window.matchMedia('(prefers-reduced-motion: reduce)');
    const onVisibilityChange = () => { if (document.hidden) stop.current(); };
    const onMotionChange = () => { if (motion.matches) stop.current(); };
    const onBlur = () => stop.current();
    const observer = new IntersectionObserver(([entry]) => {
      if (!entry.isIntersecting) stop.current();
    });
    if (node) observer.observe(node);
    document.addEventListener('visibilitychange', onVisibilityChange);
    window.addEventListener('blur', onBlur);
    motion.addEventListener('change', onMotionChange);
    return () => {
      observer.disconnect();
      document.removeEventListener('visibilitychange', onVisibilityChange);
      window.removeEventListener('blur', onBlur);
      motion.removeEventListener('change', onMotionChange);
    };
  }, [active]);

  useEffect(() => {
    if (!active || posterOnly) return;
    const controller = new AbortController();
    const id = String(doubanId ?? '').trim();
    const request = /^[1-9]\d{0,11}$/.test(id)
      ? getDoubanPreview(id, controller.signal)
      : findDoubanPreview(title, year, controller.signal);
    void request.then(data => {
      if (!controller.signal.aborted) setPreview(data);
    }).catch(() => {});
    return () => controller.abort();
  }, [active, doubanId, posterOnly, title, year]);

  const start = () => {
    if (document.hidden || !title.trim() || timer.current !== undefined || stopCurrentPreview === stop.current) return;
    stopCurrentPreview?.();
    const cancel = () => {
      window.clearTimeout(timer.current);
      timer.current = undefined;
      if (stopCurrentPreview === cancel) stopCurrentPreview = undefined;
      stop.current = () => {};
      setActive(false);
      setPreview(null);
      setPlaying(false);
      setVideoDone(false);
    };
    stop.current = cancel;
    stopCurrentPreview = cancel;
    timer.current = window.setTimeout(() => {
      timer.current = undefined;
      if (document.hidden || !document.hasFocus()) {
        cancel();
        return;
      }
      setVideoDone(window.matchMedia('(prefers-reduced-motion: reduce)').matches);
      setActive(true);
    }, 550);
  };

  const finishVideo = () => {
    setPlaying(false);
    setVideoDone(true);
  };
  const still = proxyImg(preview?.backdrop || '');
  const ambient = still || proxyImg(cover || '');
  const summary = stripHtml(preview?.abstract || description || '');
  const details = [preview?.year || year, ...(preview?.genres || []).slice(0, 2)].filter(Boolean);
  const caption = details.length > 1 ? details.join(' · ') : metadata || details[0];

  return (
    <div ref={element} className={`card-preview ${className}`} data-active={active}
      onPointerEnter={event => { if (event.pointerType === 'mouse') start(); }}
      onPointerLeave={() => stop.current()} onClickCapture={() => stop.current()}>
      {children}
      {active && (
        <div className="card-preview-overlay" data-playing={playing} data-compact={compact || undefined} aria-hidden="true">
          {ambient && <img key={ambient} className="card-preview-ambient" src={ambient} alt="" onError={event => { event.currentTarget.hidden = true; }} />}
          {still && <img key={still} className="card-preview-still" src={still} alt="" onError={event => { event.currentTarget.hidden = true; }} />}
          {preview?.trailer && !videoDone && (
            <MutedPreviewVideo key={preview.trailer} src={preview.trailer} className="card-preview-video"
              limit={14} onPlaying={() => setPlaying(true)} onEnded={finishVideo} onError={finishVideo} />
          )}
          {playing && (
            <>
              <span className="card-preview-status"><VolumeX size={12} /> <span>预告</span></span>
              <span className="card-preview-progress" />
            </>
          )}
          {!compact && (summary || caption) && (
            <div className="card-preview-copy">
              {caption && <p className="card-preview-meta">{caption}</p>}
              {summary && <p className="card-preview-summary">{summary}</p>}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
