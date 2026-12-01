import { useMemo } from 'react';
import { useNavigate } from 'react-router-dom';
import type { DoubanHomeData, MediaItem } from 'shared';
import Banner, { type BannerItem } from '../media/Banner';
import { useHomeRecommendations } from '../../hooks/useHomeRecommendations';
import { detailLink, playerLink } from '../../utils/navigate';

const recommendationKeys: Record<string, keyof DoubanHomeData> = {
  movie: 'dianying', tv: 'dianshiju', variety: 'zongyi', anime: 'dongman',
};

interface Props {
  categoryId: string;
  label: string;
  subtitle?: string;
  items: MediaItem[];
  loading: boolean;
}

export default function CategoryBanner(props: Props) {
  const homeKey = recommendationKeys[props.categoryId];
  return homeKey
    ? <RecommendationBanner homeKey={homeKey} label={props.label} />
    : <PosterBanner {...props} />;
}

function RecommendationBanner({ homeKey, label }: { homeKey: keyof DoubanHomeData; label: string }) {
  const { data, loading } = useHomeRecommendations();
  const navigate = useNavigate();
  if (loading) return <BannerLoading />;
  const items = data?.[homeKey] || [];
  if (!items.length) return null;
  const detailPath = (title: string) => `/detail/source/${encodeURIComponent(title.trim())}`;

  return <Banner items={items} label={`${label}焦点推荐`} eyebrow={`${label} · 首页精选`}
    onPlay={title => navigate(`${detailPath(title)}?play=1`)}
    onDetail={title => navigate(detailPath(title))} />;
}

function PosterBanner({ label, subtitle, items, loading }: Props) {
  const navigate = useNavigate();
  const featured = useMemo(() => {
    const names = new Set<string>();
    return items.filter(item => {
      const name = item.vod_name.trim();
      if (!name || !item.vod_pic || names.has(name)) return false;
      names.add(name);
      return true;
    }).slice(0, 12).map(item => ({
      media: item,
      id: JSON.stringify([item.site_key, item.vod_id]),
      title: item.vod_name,
      cover: item.vod_pic!,
      year: item.vod_year,
      abstract: item.vod_content || subtitle,
      genres: [item.type_name, item.vod_area, item.vod_remarks].filter((value): value is string => Boolean(value)),
    } satisfies BannerItem & { media: MediaItem }));
  }, [items, subtitle]);

  if (!featured.length) return loading ? <BannerLoading /> : null;
  const findItem = (id: string) => featured.find(item => item.id === id)?.media;

  return <Banner items={featured} label={`${label}焦点推荐`} eyebrow={`${label} · 封面精选`} previewMode="poster"
    onPlay={(_, id) => { const item = findItem(id); if (item) navigate(playerLink(item)); }}
    onDetail={(_, id) => { const item = findItem(id); if (item) navigate(detailLink(item)); }} />;
}

function BannerLoading() {
  return <div className="home-hero home-hero-loading" aria-label="正在加载焦点推荐" aria-busy="true" />;
}
