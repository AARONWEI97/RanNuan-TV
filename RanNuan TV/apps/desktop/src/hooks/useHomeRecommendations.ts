import { useEffect, useState } from 'react';
import { getDoubanHome, type DoubanHomeData } from 'shared';

const keys = ['hot', 'dianshiju', 'dianying', 'zongyi', 'dongman'] as const;
const refreshInterval = 10 * 60 * 1000;
let cachedHome: DoubanHomeData | null = null;
let cachedAt = 0;
let pendingHome: Promise<DoubanHomeData> | undefined;

function loadHome(): Promise<DoubanHomeData> {
  if (cachedHome && Date.now() - cachedAt < refreshInterval) return Promise.resolve(cachedHome);
  if (pendingHome) return pendingHome;

  pendingHome = (async () => {
    // The packaged backend may still be starting alongside the WebView.
    for (const delay of [0, 300, 500, 800, 1200, 1500]) {
      if (delay) await new Promise(resolve => window.setTimeout(resolve, delay));
      try {
        const data = await getDoubanHome();
        if (!keys.some(key => data[key]?.length)) continue;
        const merged = cachedHome ? { ...cachedHome } : { ...data };
        for (const key of keys) {
          if (data[key]?.length) merged[key] = data[key];
        }
        cachedHome = merged;
        cachedAt = Date.now();
        return merged;
      } catch {
        // Retry briefly, preserving the last usable recommendations.
      }
    }
    if (cachedHome) return cachedHome;
    throw new Error('Recommendations unavailable');
  })().finally(() => { pendingHome = undefined; });
  return pendingHome;
}

/** Share exactly the same recommendations between home and category banners. */
export function useHomeRecommendations() {
  const [data, setData] = useState(cachedHome);
  const [loading, setLoading] = useState(!cachedHome);

  useEffect(() => {
    let cancelled = false;
    const refresh = () => {
      void loadHome().then(next => {
        if (!cancelled) setData(next);
      }).catch(() => {}).finally(() => {
        if (!cancelled) setLoading(false);
      });
    };
    refresh();
    const timer = window.setInterval(refresh, refreshInterval);
    return () => { cancelled = true; window.clearInterval(timer); };
  }, []);

  return { data, loading };
}
