import React, { useEffect, useRef, useState } from 'react';
import { io, Socket } from 'socket.io-client';
import { BroadcastStatus } from '../types';

interface FloatingMonitorProps {
  visible: boolean;
  onHide: () => void;
  broadcastStatus: BroadcastStatus;
  broadcastMessage: string;
  backendUrl: string;
  sessionToken: string;
  testEvent: string;
  onLiveEvent?: (eventText: string, sender: string, text: string, kind: 'comment' | 'gift' | 'follow' | 'share' | 'like' | 'system') => void;
  onStatsUpdate?: (stats: { viewerCount?: number; likeTotal?: number }) => void;
}

export function FloatingMonitor({
  visible,
  onHide,
  broadcastStatus,
  broadcastMessage,
  backendUrl,
  sessionToken,
  testEvent,
  onLiveEvent,
  onStatsUpdate,
}: FloatingMonitorProps) {
  const [pos, setPos] = useState({ x: 20, y: 120 });
  const [expanded, setExpanded] = useState(false);
  const [viewerCount, setViewerCount] = useState(0);
  const [likeTotal, setLikeTotal] = useState(0);
  const [latestEvent, setLatestEvent] = useState('Belum ada event LIVE.');
  const [popupText, setPopupText] = useState('');
  const dragRef = useRef<{ startX: number; startY: number; origX: number; origY: number; dragged: boolean } | null>(null);
  const socketRef = useRef<Socket | null>(null);

  useEffect(() => {
    if (!visible) {
      socketRef.current?.disconnect();
      socketRef.current = null;
      return;
    }

    if (!sessionToken) {
      setLatestEvent('Hubungkan akun TikTok untuk autentikasi monitor.');
      return;
    }
    if (!backendUrl || !backendUrl.startsWith('https://')) {
      setLatestEvent('Atur HTTPS backend LIVE di Integrasi.');
      return;
    }

    const socket = io(backendUrl, {
      auth: { token: sessionToken },
      reconnection: true,
      timeout: 10000,
    });
    socketRef.current = socket;

    socket.on('connect', () => setLatestEvent('Terhubung ke relay LIVE.'));
    socket.on('connect_error', (err) => setLatestEvent(`Relay: ${err.message || 'koneksi ditolak'}`));
    socket.on('live_event', (eventData: Record<string, unknown>) => {
      const type = String(eventData.type || 'event');
      const name = String(eventData.nickname || eventData.username || 'Penonton');
      const detail =
        type === 'comment'
          ? String(eventData.text || '')
          : type === 'gift'
            ? `mengirim ${String(eventData.giftName || 'gift')} x${Number(eventData.giftCount || 1)}`
            : type === 'follow'
              ? 'mulai mengikuti'
              : type === 'share'
                ? 'membagikan LIVE'
                : type === 'join'
                  ? 'bergabung'
                  : type === 'like'
                    ? 'memberi like'
                    : String(eventData.text || type);
      const msg = `${name}: ${detail}`;
      setLatestEvent(msg);
      setPopupText(msg.slice(0, 180));
      const kind =
        type === 'comment' || type === 'gift' || type === 'follow' || type === 'share' || type === 'like'
          ? type
          : 'system';
      onLiveEvent?.(`${type.toUpperCase()} • ${msg}`, name, detail, kind);
    });
    socket.on('live_stats', (stats: { viewerCount?: number; likeTotal?: number }) => {
      if (typeof stats.viewerCount === 'number') setViewerCount(stats.viewerCount);
      if (typeof stats.likeTotal === 'number') setLikeTotal(stats.likeTotal);
      onStatsUpdate?.(stats);
    });

    return () => {
      socket.disconnect();
      socketRef.current = null;
    };
  }, [visible, backendUrl, sessionToken]);

  useEffect(() => {
    if (visible && testEvent && testEvent !== 'Belum ada event uji.') {
      setLatestEvent(testEvent);
      setPopupText(testEvent);
    }
  }, [visible, testEvent]);

  useEffect(() => {
    if (!popupText) return;
    const t = window.setTimeout(() => setPopupText(''), 3500);
    return () => window.clearTimeout(t);
  }, [popupText]);

  if (!visible) return null;

  return (
    <div
      className="fixed z-50 select-none"
      style={{ left: pos.x, top: pos.y }}
    >
      <div className="flex items-start gap-2.5">
        <button
          type="button"
          onPointerDown={(e) => {
            dragRef.current = {
              startX: e.clientX,
              startY: e.clientY,
              origX: pos.x,
              origY: pos.y,
              dragged: false,
            };
            (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
          }}
          onPointerMove={(e) => {
            const d = dragRef.current;
            if (!d) return;
            const dx = e.clientX - d.startX;
            const dy = e.clientY - d.startY;
            if (Math.abs(dx) + Math.abs(dy) > 5) d.dragged = true;
            setPos({
              x: Math.max(8, Math.min(window.innerWidth - 64, d.origX + dx)),
              y: Math.max(8, Math.min(window.innerHeight - 64, d.origY + dy)),
            });
          }}
          onPointerUp={() => {
            const d = dragRef.current;
            dragRef.current = null;
            if (d && !d.dragged) setExpanded((v) => !v);
          }}
          className="w-14 h-14 rounded-full bg-[#BE9641] border-2 border-white text-white font-extrabold text-xl shadow-2xl flex items-center justify-center cursor-grab active:cursor-grabbing shrink-0"
          aria-label="Toggle floating LIVE monitor"
        >
          G
        </button>

        {expanded ? (
          <div className="w-64 bg-[#181D27] border border-[#BE9641] rounded-2xl p-3.5 shadow-2xl space-y-1.5">
            <p className="text-xs font-bold text-[#E2BE6F]">GEOZEN · LIVE MONITOR</p>
            <p
              className={`text-xs font-bold ${
                broadcastStatus === 'live' ? 'text-[#64DC96]' : 'text-[#929DB0]'
              }`}
            >
              Status: {broadcastStatus}
            </p>
            <p className="text-[11px] text-[#B7C1D0]">{broadcastMessage}</p>
            <p className="text-[11px] font-bold text-white tabular-nums">
              Penonton: {viewerCount} · Likes: {likeTotal}
            </p>
            <p className="text-[11px] text-[#929DB0] line-clamp-2">{latestEvent}</p>
            <div className="flex justify-end gap-3 pt-1">
              <button
                type="button"
                onClick={() => setExpanded(false)}
                className="text-[10px] font-bold text-[#E2BE6F]"
              >
                TUTUP PANEL
              </button>
              <button
                type="button"
                onClick={onHide}
                className="text-[10px] font-bold text-[#929DB0] hover:text-white"
              >
                SEMBUNYIKAN
              </button>
            </div>
          </div>
        ) : popupText ? (
          <div className="max-w-[230px] bg-[#181D27] border border-[#BE9641] rounded-xl px-3 py-2 text-[11px] text-white shadow-xl">
            {popupText}
          </div>
        ) : null}
      </div>
    </div>
  );
}
