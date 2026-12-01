import { useEffect, useCallback, useRef, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { getCategory, getDoubanBackdropUrl, searchMedia } from 'shared';
import type { MediaItem, DoubanSubject, DoubanHomeData } from 'shared';
import Banner from '../components/media/Banner';
import HoverPreview from '../components/media/HoverPreview';
import { proxyImg } from '../utils/imageProxy';
import { detailLink } from '../utils/navigate';
import { useHomeRecommendations } from '../hooks/useHomeRecommendations';

const sections: { key: keyof DoubanHomeData; label: string; icon: string; path: string; count: number }[] = [
  { key: 'dianshiju', label: '电视剧', icon: '📺', path: '/tv', count: 12 },
  { key: 'dianying',  label: '电影',   icon: '🎬', path: '/movie', count: 12 },
  { key: 'zongyi',    label: '综艺',   icon: '🎪', path: '/variety', count: 12 },
  { key: 'dongman',   label: '动漫',   icon: '🐱', path: '/anime', count: 12 },
];
const homeKeys = ['hot', 'dianshiju', 'dianying', 'zongyi', 'dongman'] as const;

export default function HomePage() {
  const { data: doubanData, loading } = useHomeRecommendations();
  const navigate = useNavigate();
  const homeResolveCache = useRef<Map<string, Promise<MediaItem[]>>>(new Map());
  const homeResolvedTargets = useRef<Map<string, MediaItem[]>>(new Map());

  const resolveHomeTarget = useCallback((title: string) => {
    const key = title.trim();
    if (!key) return Promise.resolve([] as MediaItem[]);
    const cached = homeResolveCache.current.get(key);
    if (cached) return cached;

    const pending = searchMedia(key)
      .then(results => {
        const list = results || [];
        homeResolvedTargets.current.set(key, list);
        return list;
      })
      .catch(() => []);
    homeResolveCache.current.set(key, pending);
    return pending;
  }, []);

  const sourceDetailPath = useCallback((title: string) => (
    `/detail/source/${encodeURIComponent(title.trim())}`
  ), []);

  const getResolvedTarget = useCallback((title: string) => {
    return homeResolvedTargets.current.get(title.trim()) || null;
  }, []);

  // 点击豆瓣卡片：已有预解析缓存就直达具体详情；无缓存时立刻进详情加载页，不在首页等待搜索完成。
  const handleClick = useCallback((title: string) => {
    const key = title.trim();
    if (!key) return;
    const resolved = getResolvedTarget(key);
    if (resolved?.length) {
      navigate(detailLink(resolved[0]));
      return;
    }
    void resolveHomeTarget(key);
    navigate(sourceDetailPath(key));
  }, [getResolvedTarget, navigate, resolveHomeTarget, sourceDetailPath]);

  const hotItems = doubanData?.hot;

  useEffect(() => {
    hotItems?.slice(0, 4).forEach(item => {
      if (item.title) void resolveHomeTarget(item.title);
    });
  }, [hotItems, resolveHomeTarget]);

  useEffect(() => {
    if (loading) return;
    const timer = window.setTimeout(() => {
      const prefetchList = [
        ['movie', '电影'],
        ['tv', '电视剧'],
        ['variety', '综艺'],
        ['anime', '动漫'],
      ] as const;
      prefetchList.forEach(([category, fallback]) => {
        void getCategory(category, fallback, 1, 30).catch(() => {});
      });
    }, 900);
    return () => window.clearTimeout(timer);
  }, [loading]);

  // Banner 回调（依赖稳定，用 useCallback）
  const handleBannerPlay = useCallback((title: string) => {
    const key = title.trim();
    if (!key) return;
    const resolved = getResolvedTarget(key);
    if (resolved?.length) {
      navigate(`/player/${resolved[0].site_key}/${resolved[0].vod_id}`);
      return;
    }
    void resolveHomeTarget(key);
    navigate(sourceDetailPath(key));
  }, [getResolvedTarget, navigate, resolveHomeTarget, sourceDetailPath]);

  // Loading骨架屏
  if (loading) {
    return (
      <div aria-busy="true">
        <div className="home-hero home-hero-loading" />
        <div className="home-shelves">
          <div className="space-y-4">
            <div className="h-5 w-28 rounded-full bg-white/[0.04] animate-pulse" />
            <div className="home-card-grid">
              {Array.from({length: 6}).map((_, j) => (
                <div key={j} className="home-card animate-pulse">
                  <div className="home-card-cover" />
                  <div className="home-card-copy">
                    <span className="h-4 w-24 rounded-full bg-white/[0.06]" />
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
    );
  }

  // 空数据
  if (!homeKeys.some(key => doubanData?.[key]?.length)) {
    return (
      <div className="home-shelves home-shelves-no-hero flex flex-col items-center justify-center pb-20 text-zinc-500 gap-3">
        <span className="text-4xl">🎬</span>
        <p>暂无推荐，检查 API 服务</p>
        <button onClick={() => window.location.reload()} className="px-4 py-2 bg-zinc-800 rounded-lg text-sm hover:bg-zinc-700">刷新</button>
      </div>
    );
  }

  return (
    <div className="relative pb-12">
      {/* 全局流体背景 */}
      <div className="fixed inset-0 pointer-events-none overflow-hidden -z-10">
        <div className="fluid-orb" />
        <div className="fluid-orb" />
        <div className="fluid-orb" />
      </div>

      {/* Banner */}
      {!!hotItems?.length && (
        <Banner items={hotItems} onPlay={handleBannerPlay} onDetail={handleClick} />
      )}

      <div className={`home-shelves ${hotItems?.length ? '' : 'home-shelves-no-hero'}`}>
        {!!hotItems?.length && (
          <Section title="热门推荐" icon="🔥" moreLink="/movie" delay={0}>
            <DoubanGrid items={hotItems} onClick={handleClick} />
          </Section>
        )}
        {sections.map((section, idx) => {
          const items = doubanData?.[section.key] || [];
          if (!items.length) return null;
          return (
            <Section key={section.key} title={section.label} icon={section.icon} moreLink={section.path} delay={idx + 1}>
              <DoubanGrid items={items.slice(0, section.count)} onClick={handleClick} />
            </Section>
          );
        })}
      </div>
    </div>
  );
}

/** 首页影片卡片 */
function DoubanGrid({
  items,
  onClick,
}: {
  items: DoubanSubject[];
  onClick: (title: string) => void;
}) {
  return (
    <div className="home-card-grid">
      {items.map((item) => {
        const posterUrl = proxyImg(item.cover);
        return (
          <button
            type="button"
            key={item.id}
            onClick={() => onClick(item.title)}
            className="home-card"
          >
            <HoverPreview title={item.title} year={item.year} doubanId={item.id} cover={item.cover}
              description={item.abstract} className="home-card-preview">
              <div className="home-card-cover">
                <div className="home-card-art" aria-hidden="true">
                  <span>{item.title?.charAt(0) || '?'}</span>
                  {posterUrl && (
                    <img key={posterUrl} src={posterUrl} alt="" loading="lazy" decoding="async" className="home-card-poster"
                      onError={event => { event.currentTarget.hidden = true; }} />
                  )}
                  <img src={getDoubanBackdropUrl(item.id)} alt="" loading="lazy" decoding="async" className="home-card-backdrop"
                    onLoad={event => { event.currentTarget.dataset.ready = 'true'; }} />
                </div>
                {item.rate && (
                  <span className="home-card-rating"><span aria-hidden="true">★</span> {item.rate}</span>
                )}
              </div>
              <div className="home-card-copy">
                <span className="home-card-title" title={item.title}>{item.title}</span>
                {item.year && <span className="home-card-year">{item.year}</span>}
              </div>
            </HoverPreview>
          </button>
        );
      })}
    </div>
  );
}

/** 带动画的区块 */
function Section({
  title, icon, moreLink, children, delay = 0,
}: {
  title: string; icon: string; moreLink?: string;
  children: ReactNode; delay?: number;
}) {
  const navigate = useNavigate();
  return (
    <section className="mb-10 animate-reveal" style={{ animationDelay: `${delay * 0.06}s` }}>
      <div className="flex items-center justify-between mb-5">
        <div className="flex items-center gap-3">
          <span className="text-xl">{icon}</span>
          <h2 className="text-xl font-bold text-white/90 tracking-tight">{title}</h2>
          <div className="h-px flex-1 min-w-8 bg-gradient-to-r from-white/10 to-transparent ml-3" />
        </div>
        {moreLink && (
          <button
            onClick={() => navigate(moreLink)}
            className="text-xs text-white/30 hover:text-cyan-400 transition-colors duration-300 font-medium tracking-wide"
          >
            查看更多 →
          </button>
        )}
      </div>
      {children}
    </section>
  );
}
