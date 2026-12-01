import { useEffect, useRef, useState } from 'react';

interface Props {
  src: string;
  className: string;
  enabled?: boolean;
  delay?: number;
  loop?: boolean;
  limit?: number;
  onPlaying?: (src: string) => void;
  onEnded?: () => void;
  onError?: () => void;
}

export default function MutedPreviewVideo({
  src, className, enabled = true, delay = 0, loop = false, limit, onPlaying, onEnded, onError,
}: Props) {
  const ref = useRef<HTMLVideoElement>(null);
  const onErrorRef = useRef(onError);
  const [ready, setReady] = useState(false);
  const [failed, setFailed] = useState(false);

  useEffect(() => { onErrorRef.current = onError; }, [onError]);

  useEffect(() => {
    const video = ref.current;
    return () => {
      if (!video?.hasAttribute('src')) return;
      video.pause();
      video.removeAttribute('src');
      video.load();
    };
  }, []);

  useEffect(() => {
    const video = ref.current;
    if (!video || failed) return;
    if (!enabled) {
      video.pause();
      return;
    }

    let active = true;
    const timer = window.setTimeout(() => {
      video.muted = true;
      if (!video.hasAttribute('src')) video.src = src;
      void video.play().catch(error => {
        if (!active || error?.name === 'AbortError') return;
        setFailed(true);
        onErrorRef.current?.();
      });
    }, delay);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [delay, enabled, failed, src]);

  return (
    <video ref={ref} className={className} data-ready={ready && !failed}
      muted playsInline loop={loop} preload="none" disablePictureInPicture
      onPlaying={() => { setReady(true); onPlaying?.(src); }}
      onError={() => { setFailed(true); onError?.(); }}
      onEnded={onEnded}
      onTimeUpdate={limit ? event => {
        if (event.currentTarget.currentTime >= limit) {
          event.currentTarget.pause();
          onEnded?.();
        }
      } : undefined}
    />
  );
}
