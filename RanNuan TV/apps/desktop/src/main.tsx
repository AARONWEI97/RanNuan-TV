import React from 'react';
import ReactDOM from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';
import './styles/global.css';

const isTrayPanel = new URLSearchParams(window.location.search).get('tray') === '1';
const App = React.lazy(() => import('./App'));
const TrayPanel = React.lazy(() => import('./components/tray/TrayPanel'));

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <React.Suspense>
      {isTrayPanel ? <TrayPanel /> : (
        <BrowserRouter>
          <App />
        </BrowserRouter>
      )}
    </React.Suspense>
  </React.StrictMode>
);
