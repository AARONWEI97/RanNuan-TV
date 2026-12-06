import { useEffect } from 'react';
import './splash-screen.css';

interface Props {
  onFinish: () => void;
}

export default function SplashScreen({ onFinish }: Props) {
  useEffect(() => {
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    const timer = window.setTimeout(onFinish, reduced ? 320 : 3750);
    return () => window.clearTimeout(timer);
  }, [onFinish]);

  return (
    <div className="cinema-splash" role="img" aria-label="冉冉熊看着冉暖TV的银幕亮起">
      <div className="cinema-camera" aria-hidden="true">
        <div className="cinema-room">
          <div className="cinema-floor" />
        </div>
        <div className="cinema-aperture">
          <div className="cinema-screen">
            <div className="cinema-wordmark">
              <img src="/thumb_logo.png" alt="" />
              <span>冉暖<span className="cinema-tv">TV</span></span>
            </div>
          </div>
        </div>
      </div>
      <div className="cinema-foreground" aria-hidden="true">
        <div className="cinema-viewer">
          <div className="cinema-dog" />
          <div className="cinema-seat" />
        </div>
      </div>
    </div>
  );
}
