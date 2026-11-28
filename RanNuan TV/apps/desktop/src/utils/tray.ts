import { useEffect, useRef } from 'react';
import { isTauri } from '@tauri-apps/api/core';
import { emitTo, listen } from '@tauri-apps/api/event';

export type TrayPlayback = {
  title: string;
  episodeTitle?: string;
  poster?: string;
  position: number;
  duration: number;
  playing: boolean;
  hasNext: boolean;
};

export type TrayRecent = Pick<TrayPlayback, 'title' | 'episodeTitle' | 'poster' | 'position' | 'duration'> & { path: string };

type TrayEvents = {
  'tray:snapshot': { playback: TrayPlayback | null; recent: TrayRecent | null };
  'tray:request-snapshot': null;
  'tray:navigate': string;
  'tray:playback-action': 'toggle' | 'next';
};

export function sendTrayEvent<K extends keyof TrayEvents>(target: 'main' | 'tray', event: K, payload: TrayEvents[K]) {
  return isTauri() ? emitTo(target, event, payload) : Promise.resolve();
}

export function useTrayEvent<K extends keyof TrayEvents>(
  event: K,
  handler: (payload: TrayEvents[K]) => void,
  onReady?: () => void,
) {
  const callbacks = useRef({ handler, onReady });
  useEffect(() => { callbacks.current = { handler, onReady }; }, [handler, onReady]);
  useEffect(() => {
    if (!isTauri()) return;
    let disposed = false;
    const subscription = listen<TrayEvents[K]>(event, ({ payload }) => {
      if (!disposed) callbacks.current.handler(payload);
    });
    void subscription.then(() => {
      if (!disposed) callbacks.current.onReady?.();
    }, console.error);
    return () => {
      disposed = true;
      void subscription.then(unlisten => unlisten(), () => {});
    };
  }, [event]);
}

let playback: TrayPlayback | null = null;
let recent: TrayRecent | null = null;

export function publishTraySnapshot() {
  void sendTrayEvent('tray', 'tray:snapshot', { playback, recent }).catch(console.error);
}

export function setTrayPlayback(current: TrayPlayback | null) {
  playback = current;
  publishTraySnapshot();
}

export function setTrayRecent(current: TrayRecent | null) {
  recent = current;
  publishTraySnapshot();
}
