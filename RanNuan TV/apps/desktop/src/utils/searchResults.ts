import type { MediaItem, SiteInfo } from 'shared';
import { itemSiteName } from './navigate';

export type SearchResult = {
  key: string;
  item: MediaItem;
  sources: SiteInfo[];
  posters: string[];
};

function titleKey(title: string) {
  return title.normalize('NFKC').toLowerCase().replace(/[\s\p{P}]+/gu, '');
}

export function groupSearchResults(items: MediaItem[]): SearchResult[] {
  const groups = new Map<string, SearchResult>();

  for (const item of items) {
    const key = JSON.stringify([
      titleKey(item.vod_name) || `${item.site_key}:${item.vod_id}`,
      String(item.vod_year ?? '').trim(),
    ]);
    let group = groups.get(key);
    if (!group) {
      group = { key, item, sources: [], posters: [] };
      groups.set(key, group);
    }

    if (!group.item.vod_pic && item.vod_pic) {
      group.item = item;
    }
    if (item.vod_pic && !group.posters.includes(item.vod_pic)) {
      group.posters.push(item.vod_pic);
    }

    const primary = { key: item.site_key, name: itemSiteName(item), id: item.vod_id };
    for (const source of [primary, ...(item.sites ?? [])]) {
      if (source.key && source.id && !group.sources.some(existing => existing.key === source.key)) {
        group.sources.push({ ...source, name: itemSiteName({ site_key: source.key, site_name: source.name }) });
      }
    }
  }

  return Array.from(groups.values(), group => ({
    ...group,
    item: { ...group.item, sites: group.sources },
  }));
}
