import { useCallback, useEffect, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight, Info, Pause, Play, Star } from 'lucide-react';
import { getDoubanPreview, type DoubanPreview } from 'shared';
import { proxyImg } from '../../utils/imageProxy';
import { stripHtml } from '../../utils/text';
import MutedPreviewVideo from './MutedPreviewVideo';

export interface BannerItem {
  id: string;
  title: string;
  cover: string;
  rate?: string;
  year?: string;
  abstract?: string;
  genres?: string[];
}

interface Props {
  items: BannerItem[];
  onPlay: (title: string, id: string) => void;
  onDetail: (title: string, id: string) => void;
  label?: string;
  eyebrow?: string;
  previewMode?: 'trailer' | 'poster';
}

export default function Banner({ items, onPlay, onDetail, label = '首页焦点推荐', eyebrow, previewMode = 'trailer' }: Props) {
  const sectionRef = useRef<HTMLElement>(null);
  const thumbsRef = useRef<HTMLDivElement>(null);
  const activeThumbRef = useRef<HTMLButtonElement>(null);
  const [selectedId, setSelectedId] = useState('');
  const [result, setResult] = useState<{ id: string; preview: DoubanPreview }>();
  const [playingTrailer, setPlayingTrailer] = useState('');
  const [inView, setInView] = useState(false);
  const [pageVisible, setPageVisible] = useState(() => !document.hidden);
  const [motionReduced, setMotionReduced] = useState(() => window.matchMedia('(prefers-reduced-motion: reduce)').matches);
  const [autoplayPreference, setAutoplayPreference] = useState<boolean>();
  const [selectorActive, setSelectorActive] = useState(false);
  const [hoveringThumbs, setHoveringThumbs] = useState(false);

  const index = Math.max(0, items.findIndex(item => item.id === selectedId));
  const item = items[index];
  const id = item?.id;
  const preview = previewMode === 'trailer' && result?.id === id ? result.preview : undefined;
  const autoplay = autoplayPreference ?? !motionReduced;
  const canPlay = autoplay && pageVisible && inView;
  const trailerPlaying = Boolean(preview?.trailer && playingTrailer === preview.trailer);

  const select = useCallback((nextId: string) => {
    if (nextId === id) return;
    setPlayingTrailer('');
    setSelectedId(nextId);
  }, [id]);

  const advance = useCallback((step: number) => {
    const next = items[(index + step + items.length) % items.length];
    if (next) select(next.id);
  }, [index, items, select]);

  useEffect(() => {
    const section = sectionRef.current;
    if (!section) return;
    const observer = new IntersectionObserver(([entry]) => setInView(entry.intersectionRatio >= 0.3), { threshold: 0.3 });
    observer.observe(section);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    const motion = window.matchMedia('(prefers-reduced-motion: reduce)');
    const onMotionChange = () => setMotionReduced(motion.matches);
    const onVisibilityChange = () => setPageVisible(!document.hidden);
    motion.addEventListener('change', onMotionChange);
    document.addEventListener('visibilitychange', onVisibilityChange);
    return () => {
      motion.removeEventListener('change', onMotionChange);
      document.removeEventListener('visibilitychange', onVisibilityChange);
    };
  }, []);

  useEffect(() => {
    if (!id || previewMode !== 'trailer') return;
    const controller = new AbortController();
    getDoubanPreview(id, controller.signal).then(preview => {
      if (!controller.signal.aborted) setResult({ id, preview });
    }).catch(() => {});
    return () => controller.abort();
  }, [id, previewMode]);

  useEffect(() => {
    const thumbs = thumbsRef.current;
    const activeThumb = activeThumbRef.current;
    if (!thumbs || !activeThumb) return;

    const strip = thumbs.getBoundingClientRect();
    const poster = activeThumb.getBoundingClientRect();
    const left = poster.left - strip.left - 4;
    const right = poster.right - strip.right + 4;
    const offset = left < 0 ? left : Math.max(0, right);
    if (offset) thumbs.scrollBy({ left: offset, behavior: motionReduced ? 'auto' : 'smooth' });
  }, [id, index, motionReduced]);

  useEffect(() => {
    if (!canPlay || selectorActive || hoveringThumbs || items.length < 2) return;
    const timer = window.setTimeout(
      () => advance(1),
      trailerPlaying ? 14000 : 10000,
    );
    return () => window.clearTimeout(timer);
  }, [advance, canPlay, hoveringThumbs, items.length, selectorActive, trailerPlaying]);

  if (!item) return null;
  const description = stripHtml(preview?.abstract || item.abstract || '');
  const metadata = [preview?.year || item.year, ...(preview?.genres || item.genres || []).slice(0, 3)].filter(Boolean);
  const poster = proxyImg(item.cover);
  const backdrop = proxyImg(preview?.backdrop || '');

  return (
    <section ref={sectionRef} className={`home-hero${previewMode === 'poster' ? ' home-hero--poster' : ''}`} aria-label={label}>
      <div className="home-hero-media" aria-hidden="true" data-animated={canPlay}>
        {previewMode === 'poster' && poster && (
          <img key={`ambient-${poster}`} className="home-hero-ambient" src={poster} alt="" onError={event => { event.currentTarget.hidden = true; }} />
        )}
        {poster && (
          <img key={poster} className="home-hero-poster" src={poster} alt="" onError={event => { event.currentTarget.hidden = true; }} />
        )}
        {backdrop && <Backdrop key={backdrop} src={backdrop} />}
        {preview?.trailer && (
          <MutedPreviewVideo key={preview.trailer} src={preview.trailer} className="home-hero-video"
            enabled={canPlay} delay={450} loop onPlaying={setPlayingTrailer} onError={() => setPlayingTrailer('')} />
        )}
      </div>
      <div className="home-hero-shade" aria-hidden="true" />

      <div className="home-hero-inner">
        <div className="home-hero-copy">
          {eyebrow && <p className="home-hero-eyebrow">{eyebrow}</p>}
          <div className="home-hero-meta">
            {item.rate && <span className="home-hero-rating"><Star size={15} fill="currentColor" /> 豆瓣 {item.rate}</span>}
            {metadata.length > 0 && <span>{metadata.join(' · ')}</span>}
          </div>
          <h1>{item.title}</h1>
          {description && <p className="home-hero-description">{description}</p>}
          <div className="home-hero-actions">
            <button type="button" className="home-hero-play" onClick={() => onPlay(item.title, item.id)}>
              <Play size={18} fill="currentColor" /> 立即播放
            </button>
            <button type="button" className="home-hero-detail" onClick={() => onDetail(item.title, item.id)}>
              <Info size={17} /> 详情
            </button>
          </div>
        </div>

        <div className="home-hero-picker">
          <div className="home-hero-controls">
            {items.length > 1 && (
              <span className="home-hero-position">
                <span aria-hidden="true">{index + 1} / {items.length}</span>
                <span className="sr-only">第 {index + 1} 部，共 {items.length} 部</span>
              </span>
            )}
            <button type="button" aria-label={autoplay ? '暂停自动预览' : '开启自动预览'}
              title={autoplay ? '暂停自动预览' : '开启自动预览'} onClick={() => setAutoplayPreference(!autoplay)}>
              {autoplay ? <Pause size={15} /> : <Play size={15} />}
            </button>
            {items.length > 1 && (
              <>
                <button type="button" aria-label="上一部" title="上一部" onClick={() => advance(-1)}><ChevronLeft size={17} /></button>
                <button type="button" aria-label="下一部" title="下一部" onClick={() => advance(1)}><ChevronRight size={17} /></button>
              </>
            )}
          </div>
          <div ref={thumbsRef} className="home-hero-thumbs" role="group" aria-label="切换推荐影片"
            onMouseEnter={() => setHoveringThumbs(true)}
            onMouseLeave={() => setHoveringThumbs(false)}
            onFocus={() => setSelectorActive(true)}
            onBlur={event => { if (!event.currentTarget.contains(event.relatedTarget)) setSelectorActive(false); }}>
            {items.map((entry, entryIndex) => (
              <button type="button" key={entry.id} className="home-hero-thumb"
                ref={entryIndex === index ? activeThumbRef : undefined}
                aria-pressed={entryIndex === index} aria-label={entry.title} title={entry.title}
                onClick={() => select(entry.id)}>
                <span className="home-hero-thumb-image">
                  {entry.title.charAt(0)}
                  {entry.cover && (
                    <img src={proxyImg(entry.cover)} alt="" loading="lazy"
                      onError={event => { event.currentTarget.hidden = true; }} />
                  )}
                </span>
                <span className="home-hero-thumb-title">{entry.title}</span>
              </button>
            ))}
          </div>
        </div>
      </div>
    </section>
  );
}

function Backdrop({ src }: { src: string }) {
  const [loaded, setLoaded] = useState(false);
  return <img className="home-hero-backdrop" src={src} alt="" data-ready={loaded} onLoad={() => setLoaded(true)} />;
}
