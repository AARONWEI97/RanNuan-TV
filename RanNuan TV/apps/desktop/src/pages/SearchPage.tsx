import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { searchMediaStream, useFavoriteStore, type MediaItem } from 'shared';
import { ArrowUpDown, ChevronDown, Clapperboard, Heart, Layers, Search, X } from 'lucide-react';
import { detailLink } from '../utils/navigate';
import { proxyImg } from '../utils/imageProxy';
import { groupSearchResults, type SearchResult } from '../utils/searchResults';
import HoverPreview, { mediaPreviewProps } from '../components/media/HoverPreview';
import './search.css';

type SortOrder = 'default' | 'name' | 'source';
type SearchStatus = 'loading' | 'done' | 'error' | 'cancelled';
const searchCache = new Map<string, MediaItem[]>();

function SearchPoster({ result }: { result: SearchResult }) {
  const { item, posters } = result;
  const [index, setIndex] = useState(0);
  const [thumbnail, setThumbnail] = useState('');
  const poster = posters.length ? posters[index] : index === 0 ? thumbnail : '';
  const { site_key: siteKey, vod_id: id } = item;

  useEffect(() => {
    if (posters.length || !siteKey || !id) return;
    const controller = new AbortController();
    const query = new URLSearchParams({ site_key: siteKey, id });
    fetch(`http://localhost:3000/api/thumbnail?${query}`, { signal: controller.signal })
      .then(response => response.ok ? response.json() : null)
      .then(data => { if (data?.vod_pic && !controller.signal.aborted) setThumbnail(data.vod_pic); })
      .catch(() => {});
    return () => controller.abort();
  }, [posters.length, siteKey, id]);

  return (
    <span className="search-poster" aria-hidden="true">
      <Clapperboard size={32} strokeWidth={1.35} />
      {poster && (
        <img key={poster} src={proxyImg(poster)} alt="" loading="lazy" decoding="async"
          onError={() => setIndex(index + 1)} />
      )}
    </span>
  );
}

function SearchResultCard({ result }: { result: SearchResult }) {
  const { item, sources } = result;
  const favorite = useFavoriteStore(state => state.items.find(saved =>
    saved.site_key === item.site_key && saved.vod_id === item.vod_id ||
    sources.some(source => saved.site_key === source.key && String(saved.vod_id) === String(source.id))
  ));
  const add = useFavoriteStore(state => state.addToFavorites);
  const remove = useFavoriteStore(state => state.removeFromFavorites);
  const favoriteLabel = favorite ? '取消收藏' : '收藏';
  const meta = [...new Set([item.vod_year, item.type_name, item.vod_area].filter(Boolean))].join(' · ');
  const sourceNames = sources.map(source => source.name).join('、');

  return (
    <li className="search-result">
      <Link className="search-result-link" to={detailLink(item)} aria-label={`查看 ${item.vod_name}`}>
        <HoverPreview {...mediaPreviewProps(item)} className="search-result-cover" compact>
          <SearchPoster key={JSON.stringify([item.site_key, item.vod_id, result.posters])} result={result} />
          {item.vod_remarks && <span className="search-result-remark" title={item.vod_remarks}>{item.vod_remarks}</span>}
        </HoverPreview>
        <div className="search-result-copy">
          <h2 title={item.vod_name}>{item.vod_name}</h2>
          {meta && <p className="search-result-meta" title={meta}>{meta}</p>}
          {sources.length > 0 && (
            <span className="search-result-sources" title={sourceNames}>
              <Layers size={13} />
              <span>{sources.length > 1 ? `${sources.length} 个来源` : sourceNames}</span>
            </span>
          )}
        </div>
      </Link>
      <button type="button" className="search-icon-button search-favorite" title={favoriteLabel}
        aria-label={`${favoriteLabel} ${item.vod_name}`} aria-pressed={Boolean(favorite)}
        onClick={() => favorite ? remove(favorite) : add(item)}>
        <Heart size={16} fill={favorite ? 'currentColor' : 'none'} />
      </button>
    </li>
  );
}

function SearchResults({ query }: { query: string }) {
  const [searchParams, setSearchParams] = useSearchParams();
  const [keyword, setKeyword] = useState(query);
  const [items, setItems] = useState<MediaItem[]>(() => searchCache.get(query) ?? []);
  const [status, setStatus] = useState<SearchStatus>(query ? 'loading' : 'done');
  const [progress, setProgress] = useState({ completed: 0, total: 0, phase: '' });
  const [sourceKey, setSourceKey] = useState('');
  const [sort, setSort] = useState<SortOrder>('default');
  const [attempt, setAttempt] = useState(0);
  const input = useRef<HTMLInputElement>(null);
  const activeSearch = useRef<AbortController | null>(null);

  useEffect(() => {
    if (!query) return;
    const controller = new AbortController();
    activeSearch.current = controller;
    const received = new Map<string, MediaItem>();
    let merged: MediaItem[] | undefined;
    setStatus('loading');
    setProgress({ completed: 0, total: 0, phase: '' });

    void searchMediaStream(
      query,
      videos => {
        if (controller.signal.aborted || merged) return;
        for (const video of videos) {
          const key = `${video.site_key}:${video.vod_id || video.vod_name}`;
          const previous = received.get(key);
          if (!previous?.vod_pic) received.set(key, video);
        }
        setItems(Array.from(received.values()));
      },
      next => {
        if (!controller.signal.aborted) setProgress({ ...next, phase: next.phase || '' });
      },
      controller.signal,
      videos => {
        if (controller.signal.aborted) return;
        merged = videos;
        setItems(videos);
      },
    ).then(() => {
      if (controller.signal.aborted) return;
      const results = merged ?? Array.from(received.values());
      if (searchCache.size >= 20 && !searchCache.has(query)) {
        const oldest = searchCache.keys().next().value;
        if (oldest !== undefined) searchCache.delete(oldest);
      }
      searchCache.set(query, results);
      setItems(results);
      setStatus('done');
    }).catch(() => {
      if (!controller.signal.aborted) setStatus('error');
    });

    return () => controller.abort();
  }, [query, attempt]);

  const groups = useMemo(() => groupSearchResults(items), [items]);
  const sources = useMemo(() => {
    const counts = new Map<string, { name: string; count: number }>();
    for (const group of groups) {
      for (const source of group.sources) {
        const previous = counts.get(source.key);
        counts.set(source.key, { name: source.name, count: (previous?.count ?? 0) + 1 });
      }
    }
    return counts;
  }, [groups]);

  const visible = useMemo(() => {
    const selected = sourceKey
      ? groups.filter(group => group.sources.some(source => source.key === sourceKey))
      : groups;
    if (sort === 'name') return [...selected].sort((a, b) => a.item.vod_name.localeCompare(b.item.vod_name, 'zh'));
    if (sort === 'source') return [...selected].sort((a, b) =>
      (a.sources[0]?.name || '').localeCompare(b.sources[0]?.name || '', 'zh'));
    return selected;
  }, [groups, sourceKey, sort]);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const text = keyword.trim();
    if (!text) return;
    if (text === query && searchParams.has('wd')) setAttempt(value => value + 1);
    else setSearchParams({ wd: text });
  };

  const cancel = () => {
    activeSearch.current?.abort();
    setStatus('cancelled');
  };

  const loading = status === 'loading';
  const progressPercent = progress.total > 0 ? Math.min(100, progress.completed / progress.total * 100) : 0;
  const notice = loading
    ? progress.phase === 'scanning' ? '正在扩大搜索范围' : '正在搜索资源站'
    : status === 'error' ? '搜索失败' : status === 'cancelled' ? '搜索已停止' : '';

  return (
    <section className="search-page" aria-labelledby="search-heading">
      <h1 id="search-heading">{query ? '搜索结果' : '搜索'}</h1>
      <form className="search-form" role="search" onSubmit={submit}>
        <div className="search-field">
          <Search size={19} aria-hidden="true" />
          <input ref={input} value={keyword} onChange={event => setKeyword(event.target.value)}
            type="search" aria-label="搜索影片、剧集或演员" placeholder="搜索影片、剧集或演员" autoFocus={!query} />
          {keyword && (
            <button className="search-icon-button" type="button" aria-label="清空关键词" title="清空关键词"
              onClick={() => { setKeyword(''); input.current?.focus(); }}>
              <X size={17} />
            </button>
          )}
        </div>
        <button type="submit" className="search-submit" disabled={!keyword.trim()}>搜索</button>
      </form>

      {query && (
        <div className="search-toolbar">
          <div className="search-summary" role="status">
            <span><strong>{visible.length}</strong> 部作品</span>
            {notice && <span className="search-notice">{notice}</span>}
            {loading && <button type="button" className="search-text-action" onClick={cancel}>停止</button>}
            {status === 'error' && (
              <button type="button" className="search-text-action" onClick={() => setAttempt(value => value + 1)}>重试</button>
            )}
          </div>
          {(groups.length > 0 || sourceKey) && (
            <div className="search-filters">
              <label className="search-select">
                <Layers size={15} aria-hidden="true" />
                <select aria-label="筛选来源" value={sourceKey} onChange={event => setSourceKey(event.target.value)}>
                  <option value="">全部来源</option>
                  {sourceKey && !sources.has(sourceKey) && <option value={sourceKey}>{sourceKey}（0）</option>}
                  {Array.from(sources, ([key, source]) => (
                    <option key={key} value={key}>{source.name}（{source.count}）</option>
                  ))}
                </select>
                <ChevronDown size={14} aria-hidden="true" />
              </label>
              <label className="search-select">
                <ArrowUpDown size={14} aria-hidden="true" />
                <select aria-label="排序" value={sort} onChange={event => setSort(event.target.value as SortOrder)}>
                  <option value="default">默认排序</option>
                  <option value="name">按片名</option>
                  <option value="source">按来源</option>
                </select>
                <ChevronDown size={14} aria-hidden="true" />
              </label>
            </div>
          )}
          {loading && (
            <div className="search-progress" aria-hidden="true">
              <span className={progress.total > 0 ? '' : 'is-indeterminate'}
                style={progress.total > 0 ? { width: `${progressPercent}%` } : undefined} />
            </div>
          )}
        </div>
      )}

      {visible.length > 0 ? (
        <ul className="search-results" aria-label="搜索结果列表">
          {visible.map(result => <SearchResultCard result={result} key={result.key} />)}
        </ul>
      ) : !loading && (
        <div className="search-empty">
          <Search size={28} strokeWidth={1.4} aria-hidden="true" />
          <p>{!query ? '搜索你想看的内容' : status === 'error' ? '暂时无法获取结果' :
            status === 'cancelled' ? '没有已找到的作品' : '没有找到相关作品'}</p>
        </div>
      )}
    </section>
  );
}

export default function SearchPage() {
  const [params] = useSearchParams();
  const query = (params.get('wd') || params.get('type') || '').trim();
  return <SearchResults key={query} query={query} />;
}
