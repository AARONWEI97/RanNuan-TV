import { Outlet, useLocation, useMatch, useNavigate } from 'react-router-dom';
import Sidebar from './Sidebar';
import TopBar from './TopBar';
import TitleBar from './TitleBar';
import './home-layout.css';

const heroRoutes = new Set(['/', '/movie', '/tv', '/variety', '/anime', '/short-drama', '/sports']);

export default function Layout({ enteringCinema }: { enteringCinema: boolean }) {
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const isHeroPage = heroRoutes.has(pathname);
  const isSearchPage = useMatch('/search');
  const isPlayerPage = useMatch('/player/:siteKey/:id');

  return (
    <div className={`flex h-screen bg-zinc-950 text-white overflow-hidden ${isHeroPage ? 'home-shell' : ''} ${enteringCinema ? 'cinema-destination' : ''}`}>
      <Sidebar onNavigate={navigate} />
      <div className="flex-1 flex flex-col min-w-0 min-h-0">
        <div className={isHeroPage ? 'home-chrome' : 'shrink-0'}>
          <TitleBar />
          {!isSearchPage && <TopBar onNavigate={navigate} />}
        </div>
        <main
          key={isHeroPage ? pathname : isPlayerPage ? 'player' : 'inner'}
          className={`flex-1 min-h-0 ${isPlayerPage ? 'overflow-clip' : `overflow-y-auto ${isHeroPage ? 'home-main' : 'p-6'}`}`}
        >
          <Outlet />
        </main>
      </div>
    </div>
  );
}
