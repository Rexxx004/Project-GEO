import React, { useMemo, useRef, useState } from 'react';
import {
  AlignLeft,
  ArrowDown,
  ArrowLeft,
  ArrowUp,
  Bell,
  Copy,
  Eye,
  EyeOff,
  Globe,
  Image as ImageIcon,
  Layers,
  LayoutTemplate,
  Lock,
  Monitor,
  Music2,
  Plus,
  Redo2,
  RefreshCw,
  SlidersHorizontal,
  Square,
  Trash2,
  Type,
  Undo2,
  Unlock,
  Upload,
  X,
} from 'lucide-react';
import type { Language, Layer, OverlayPreset, SongRequestItem } from '../types/geozen';
import {
  COLOR_PALETTE,
  GEOZEN_TEMPLATES,
  MUSIC_STYLES,
  SOURCE_TYPES,
  sourceDescription,
} from '../data/catalog';
import { isValidHttpsSourceUrl } from '../utils/validation';
import { OverlayPreviewCanvas } from './OverlayPreviewCanvas';

interface OverlayEditorProps {
  language: Language;
  presets: OverlayPreset[];
  activePresetIndex: number;
  outputPresetIndex: number;
  selectedLayerId: number;
  onBack: () => void;
  onSelectLayer: (id: number) => void;
  onSelectPreset: (index: number) => void;
  onSetOutputPreset: (index: number) => void;
  onCreatePreset: (name: string) => void;
  onRenamePreset: (index: number, name: string) => void;
  onDuplicatePreset: (index: number) => void;
  onDeletePreset: (index: number) => void;
  onUpdatePresetSize: (width: number, height: number) => void;
  onAddLayer: (source: string) => void;
  onUpdateLayer: (id: number, patch: Partial<Layer>) => void;
  onDeleteLayer: (id: number) => void;
  onDuplicateLayer: (id: number) => void;
  onMoveLayerOrder: (id: number, dir: 'up' | 'down') => void;
  onApplyTemplate: (name: string, elements: string[]) => void;
  onUndo: () => void;
  onRedo: () => void;
  canUndo: boolean;
  canRedo: boolean;
  onCheckpoint: () => void;
  testEvent: string;
  nowPlaying: SongRequestItem | null;
  queue: SongRequestItem[];
  captureStream: MediaStream | null;
}

function LayerIcon({ type }: { type: string }) {
  switch (type) {
    case 'Screen Capture':
    case 'Game Capture':
      return <Monitor className="w-3.5 h-3.5" />;
    case 'Browser Source':
      return <Globe className="w-3.5 h-3.5" />;
    case 'Image / Logo':
      return <ImageIcon className="w-3.5 h-3.5" />;
    case 'Text':
      return <Type className="w-3.5 h-3.5" />;
    case 'Running Text':
      return <AlignLeft className="w-3.5 h-3.5" />;
    case 'LIVE Alert':
      return <Bell className="w-3.5 h-3.5" />;
    case 'Music Widget':
      return <Music2 className="w-3.5 h-3.5" />;
    default:
      return <Square className="w-3.5 h-3.5" />;
  }
}

export function OverlayEditor({
  language,
  presets,
  activePresetIndex,
  outputPresetIndex,
  selectedLayerId,
  onBack,
  onSelectLayer,
  onSelectPreset,
  onSetOutputPreset,
  onCreatePreset,
  onRenamePreset,
  onDuplicatePreset,
  onDeletePreset,
  onUpdatePresetSize,
  onAddLayer,
  onUpdateLayer,
  onDeleteLayer,
  onDuplicateLayer,
  onMoveLayerOrder,
  onApplyTemplate,
  onUndo,
  onRedo,
  canUndo,
  canRedo,
  onCheckpoint,
  testEvent,
  nowPlaying,
  queue,
  captureStream,
}: OverlayEditorProps) {
  const en = language === 'en';
  const preset = presets[activePresetIndex] || presets[0];
  const selectedLayer = useMemo(
    () => preset.layers.find((l) => l.id === selectedLayerId) || null,
    [preset.layers, selectedLayerId]
  );

  // Floating drawers start CLOSED so the canvas is 100% unobstructed when editing
  const [layersOpen, setLayersOpen] = useState(false);
  const [inspectorOpen, setInspectorOpen] = useState(false);
  const [presetMenuOpen, setPresetMenuOpen] = useState(false);
  const [interactLayerId, setInteractLayerId] = useState<number>(-1);

  const [showAddModal, setShowAddModal] = useState(false);
  const [showTemplateModal, setShowTemplateModal] = useState(false);
  const [showBrowserModal, setShowBrowserModal] = useState(false);
  const [showNewPresetModal, setShowNewPresetModal] = useState(false);
  const [showRenameModal, setShowRenameModal] = useState(false);
  const [showSizeModal, setShowSizeModal] = useState(false);

  const [browserUrl, setBrowserUrl] = useState('https://');
  const [browserError, setBrowserError] = useState('');
  const [presetNameInput, setPresetNameInput] = useState('');
  const [sizeW, setSizeW] = useState(String(preset.width));
  const [sizeH, setSizeH] = useState(String(preset.height));
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const handleImagePick = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file || !selectedLayer) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        onCheckpoint();
        onUpdateLayer(selectedLayer.id, { detail: reader.result });
      }
    };
    reader.readAsDataURL(file);
    e.target.value = '';
  };

  const isSelectedCapture =
    selectedLayer?.type === 'Screen Capture' || selectedLayer?.type === 'Game Capture';

  return (
    <div className="fixed inset-0 z-40 flex flex-col bg-[#070A10] text-slate-100 select-none">
      {/* Ultra-compact top studio bar */}
      <header className="h-12 px-2.5 sm:px-4 bg-[#101622]/95 border-b border-white/10 flex items-center justify-between gap-2 shrink-0">
        <div className="flex items-center gap-1.5 min-w-0">
          <button
            type="button"
            onClick={onBack}
            title={en ? 'Back to Home' : 'Kembali ke Home'}
            className="p-2 rounded-lg text-slate-300 hover:bg-white/10 hover:text-white shrink-0"
          >
            <ArrowLeft className="w-4 h-4" />
          </button>

          <div className="relative flex items-center gap-1 min-w-0">
            <select
              aria-label={en ? 'Preset' : 'Preset'}
              value={activePresetIndex}
              onChange={(e) => onSelectPreset(Number(e.target.value))}
              className="bg-[#1B2332] border border-white/10 rounded-lg px-2 py-1 text-xs font-medium text-white max-w-[130px] sm:max-w-[180px] truncate focus:outline-none focus:border-[var(--geo-accent)]"
            >
              {presets.map((p, i) => (
                <option key={`${p.name}-${i}`} value={i}>
                  {p.name}
                  {i === outputPresetIndex ? ' ★' : ''}
                </option>
              ))}
            </select>

            <button
              type="button"
              onClick={() => setPresetMenuOpen((v) => !v)}
              className="px-2 py-1 text-[11px] rounded-lg border border-white/10 text-slate-300 hover:text-white hover:bg-white/10 whitespace-nowrap shrink-0"
            >
              ···
            </button>

            {presetMenuOpen && (
              <>
                <div className="fixed inset-0 z-40" onClick={() => setPresetMenuOpen(false)} />
                <div className="absolute left-0 top-full mt-1.5 z-50 w-44 bg-[#141B29] border border-white/15 rounded-xl shadow-2xl p-1.5 text-xs">
                  {activePresetIndex !== outputPresetIndex && (
                    <button
                      type="button"
                      onClick={() => {
                        onSetOutputPreset(activePresetIndex);
                        setPresetMenuOpen(false);
                      }}
                      className="w-full text-left px-2.5 py-1.5 rounded-lg text-[var(--geo-accent)] hover:bg-white/10 font-medium"
                    >
                      {en ? 'Set as Output' : 'Jadikan Output'}
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => {
                      setSizeW(String(preset.width));
                      setSizeH(String(preset.height));
                      setPresetMenuOpen(false);
                      setShowSizeModal(true);
                    }}
                    className="w-full text-left px-2.5 py-1.5 rounded-lg text-slate-200 hover:bg-white/10"
                  >
                    {en ? 'Canvas size' : 'Ukuran kanvas'} ({preset.width}×{preset.height})
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setPresetNameInput('');
                      setPresetMenuOpen(false);
                      setShowNewPresetModal(true);
                    }}
                    className="w-full text-left px-2.5 py-1.5 rounded-lg text-slate-200 hover:bg-white/10"
                  >
                    {en ? 'New preset' : 'Preset baru'}
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setPresetNameInput(preset.name);
                      setPresetMenuOpen(false);
                      setShowRenameModal(true);
                    }}
                    className="w-full text-left px-2.5 py-1.5 rounded-lg text-slate-200 hover:bg-white/10"
                  >
                    {en ? 'Rename' : 'Ubah nama'}
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      onDuplicatePreset(activePresetIndex);
                      setPresetMenuOpen(false);
                    }}
                    className="w-full text-left px-2.5 py-1.5 rounded-lg text-slate-200 hover:bg-white/10"
                  >
                    {en ? 'Duplicate' : 'Duplikat'}
                  </button>
                  <button
                    type="button"
                    disabled={presets.length <= 1}
                    onClick={() => {
                      onDeletePreset(activePresetIndex);
                      setPresetMenuOpen(false);
                    }}
                    className="w-full text-left px-2.5 py-1.5 rounded-lg text-rose-400 hover:bg-rose-500/10 disabled:opacity-35"
                  >
                    {en ? 'Delete' : 'Hapus'}
                  </button>
                </div>
              </>
            )}
          </div>

          <span className="hidden md:inline text-[11px] font-mono tabular-nums text-slate-400 ml-1">
            {preset.width}×{preset.height}
          </span>
        </div>

        <div className="flex items-center gap-1 shrink-0">
          <button
            type="button"
            onClick={() => {
              setLayersOpen((v) => !v);
              if (window.innerWidth < 768 && !layersOpen) setInspectorOpen(false);
            }}
            className={`flex items-center gap-1 px-2 py-1.5 rounded-lg border text-[11px] font-medium whitespace-nowrap transition-colors ${
              layersOpen
                ? 'border-[var(--geo-accent)] bg-[var(--geo-accent-soft)] text-[var(--geo-accent)]'
                : 'border-white/10 text-slate-300 hover:bg-white/10 hover:text-white'
            }`}
            title={en ? 'Layers' : 'Lapisan'}
          >
            <Layers className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">{en ? 'Layers' : 'Lapisan'}</span>
            <span className="font-mono text-[10px] opacity-80">{preset.layers.length}</span>
          </button>
          <button
            type="button"
            onClick={() => {
              setInspectorOpen((v) => !v);
              if (window.innerWidth < 768 && !inspectorOpen) setLayersOpen(false);
            }}
            className={`flex items-center gap-1 px-2 py-1.5 rounded-lg border text-[11px] font-medium whitespace-nowrap transition-colors ${
              inspectorOpen
                ? 'border-[var(--geo-accent)] bg-[var(--geo-accent-soft)] text-[var(--geo-accent)]'
                : 'border-white/10 text-slate-300 hover:bg-white/10 hover:text-white'
            }`}
            title={en ? 'Element' : 'Elemen'}
          >
            <SlidersHorizontal className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">{en ? 'Element' : 'Elemen'}</span>
          </button>
          <div className="w-px h-4 bg-white/10 mx-0.5 hidden sm:block" />
          <button
            type="button"
            onClick={onUndo}
            disabled={!canUndo}
            title="Undo"
            className="p-1.5 rounded-lg text-slate-300 hover:bg-white/10 disabled:opacity-30"
          >
            <Undo2 className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={onRedo}
            disabled={!canRedo}
            title="Redo"
            className="p-1.5 rounded-lg text-slate-300 hover:bg-white/10 disabled:opacity-30"
          >
            <Redo2 className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => setShowTemplateModal(true)}
            title={en ? 'Templates' : 'Template'}
            className="p-1.5 rounded-lg text-slate-300 hover:bg-white/10"
          >
            <LayoutTemplate className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => setShowAddModal(true)}
            className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-xs font-semibold hover:opacity-90 whitespace-nowrap ml-0.5"
          >
            <Plus className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">{en ? 'Add' : 'Tambah'}</span>
          </button>
        </div>
      </header>

      {/* Zero-Overlap Split Workspace: Docked panels never cover the canvas */}
      <div className="flex-1 min-h-0 flex flex-col md:flex-row overflow-hidden">
        {/* Docked Left Layers Panel (desktop: left rail, mobile: bottom split pane) */}
        {layersOpen && (
          <aside className="order-2 md:order-1 h-[38%] md:h-full md:w-60 shrink-0 bg-[#101622] border-t md:border-t-0 md:border-r border-white/10 flex flex-col overflow-hidden">
            <div className="flex items-center justify-between px-3 py-2 border-b border-white/10 shrink-0">
              <div className="flex items-center gap-1.5 text-xs font-semibold text-white">
                <Layers className="w-3.5 h-3.5 text-[var(--geo-accent)]" />
                {en ? 'Layers' : 'Lapisan'} ({preset.layers.length})
              </div>
              <button
                type="button"
                onClick={() => setLayersOpen(false)}
                className="p-1 rounded hover:bg-white/10 text-slate-400 hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto p-2 space-y-1">
              {preset.layers.length === 0 ? (
                <div className="py-10 text-center text-xs text-slate-400">
                  {en ? 'No layers yet.' : 'Belum ada layer.'}
                </div>
              ) : (
                [...preset.layers].reverse().map((layer) => {
                  const active = layer.id === selectedLayerId;
                  const isCap = layer.type === 'Screen Capture' || layer.type === 'Game Capture';
                  return (
                    <div
                      key={layer.id}
                      onClick={() => onSelectLayer(layer.id)}
                      className={`p-2 rounded-lg flex items-center gap-2 cursor-pointer transition-colors ${
                        active ? 'bg-[var(--geo-accent-soft)] ring-1 ring-[var(--geo-accent-border)]' : 'hover:bg-white/5'
                      }`}
                    >
                      <span className={active ? 'text-[var(--geo-accent)]' : 'text-slate-400'}>
                        <LayerIcon type={layer.type} />
                      </span>
                      <div className="min-w-0 flex-1">
                        <div className="text-[11px] font-medium text-white truncate">{layer.type}</div>
                        <div className="text-[10px] text-slate-400 truncate">
                          {layer.detail || (isCap ? 'Base' : 'Default')}
                        </div>
                      </div>
                      <div className="flex items-center gap-0.5 shrink-0">
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            onMoveLayerOrder(layer.id, 'up');
                          }}
                          className="p-1 text-slate-400 hover:text-white"
                        >
                          <ArrowUp className="w-3 h-3" />
                        </button>
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            onMoveLayerOrder(layer.id, 'down');
                          }}
                          className="p-1 text-slate-400 hover:text-white"
                        >
                          <ArrowDown className="w-3 h-3" />
                        </button>
                        <button
                          type="button"
                          disabled={isCap}
                          onClick={(e) => {
                            e.stopPropagation();
                            onCheckpoint();
                            onUpdateLayer(layer.id, { visible: !layer.visible });
                          }}
                          className="p-1 text-slate-400 hover:text-white disabled:opacity-30"
                        >
                          {layer.visible || isCap ? (
                            <Eye className="w-3 h-3" />
                          ) : (
                            <EyeOff className="w-3 h-3" />
                          )}
                        </button>
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </aside>
        )}

        {/* Center Unobstructed Canvas Stage */}
        <div className="order-1 md:order-2 flex-1 min-w-0 min-h-0 flex items-center justify-center p-2 sm:p-4 overflow-hidden bg-[#070A10]">
          <OverlayPreviewCanvas
            layers={preset.layers}
            width={preset.width}
            height={preset.height}
            language={language}
            testEvent={testEvent}
            nowPlaying={nowPlaying}
            queue={queue}
            captureStream={captureStream}
            interactive
            selectedLayerId={selectedLayerId}
            allowWebInteractId={interactLayerId}
            onSelectLayer={(id) => {
              onSelectLayer(id);
              if (id !== interactLayerId) setInteractLayerId(-1);
            }}
            onCheckpoint={onCheckpoint}
            onMoveLayer={(id, x, y) => onUpdateLayer(id, { x, y })}
            onResizeLayer={(id, width, height) => onUpdateLayer(id, { width, height })}
            maxHeightClass="h-full border-white/10 bg-[#05070C]"
          />
        </div>

        {/* Docked Right Element Inspector Panel (desktop: right rail, mobile: bottom split pane) */}
        {inspectorOpen && (
          <aside className="order-2 md:order-3 h-[42%] md:h-full md:w-72 shrink-0 bg-[#101622] border-t md:border-t-0 md:border-l border-white/10 flex flex-col overflow-hidden">
            <div className="flex items-center justify-between px-3 py-2 border-b border-white/10 shrink-0">
              <div className="flex items-center gap-1.5 text-xs font-semibold text-white truncate">
                <SlidersHorizontal className="w-3.5 h-3.5 text-[var(--geo-accent)]" />
                {selectedLayer ? selectedLayer.type : en ? 'Element Settings' : 'Pengaturan Elemen'}
              </div>
              <button
                type="button"
                onClick={() => setInspectorOpen(false)}
                className="p-1 rounded hover:bg-white/10 text-slate-400 hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto p-3 space-y-3 text-xs select-text">
              {!selectedLayer ? (
                <div className="py-12 text-center text-xs text-slate-400 px-3">
                  {en
                    ? 'Tap any element on the canvas or in Layers to edit it.'
                    : 'Klik elemen di kanvas atau Lapisan untuk mengeditnya.'}
                </div>
              ) : (
                <>
                  {/* Quick actions */}
                  <div className="flex items-center gap-1.5">
                    <button
                      type="button"
                      onClick={() => {
                        onCheckpoint();
                        onUpdateLayer(selectedLayer.id, { locked: !selectedLayer.locked });
                      }}
                      className="flex-1 py-1.5 rounded-lg bg-white/10 hover:bg-white/15 text-[11px] flex items-center justify-center gap-1"
                    >
                      {selectedLayer.locked ? <Lock className="w-3 h-3 text-[var(--geo-accent)]" /> : <Unlock className="w-3 h-3" />}
                      {selectedLayer.locked ? (en ? 'Locked' : 'Terkunci') : en ? 'Lock' : 'Kunci'}
                    </button>
                    <button
                      type="button"
                      onClick={() => onDuplicateLayer(selectedLayer.id)}
                      className="p-1.5 rounded-lg bg-white/10 hover:bg-white/15"
                      title="Duplicate"
                    >
                      <Copy className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => onDeleteLayer(selectedLayer.id)}
                      className="p-1.5 rounded-lg bg-rose-500/15 hover:bg-rose-500/25 text-rose-400"
                      title="Delete"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>

                  {/* Transform */}
                  <div className="space-y-2 pt-2 border-t border-white/10">
                    <SliderField label="X" value={selectedLayer.x} min={0} max={0.96} step={0.01} display={`${Math.round(selectedLayer.x * 100)}%`} onChange={(v) => onUpdateLayer(selectedLayer.id, { x: v })} />
                    <SliderField label="Y" value={selectedLayer.y} min={0} max={0.96} step={0.01} display={`${Math.round(selectedLayer.y * 100)}%`} onChange={(v) => onUpdateLayer(selectedLayer.id, { y: v })} />
                    <SliderField label={en ? 'Width' : 'Lebar'} value={selectedLayer.width} min={0.04} max={1} step={0.01} display={`${Math.round(selectedLayer.width * 100)}%`} onChange={(v) => onUpdateLayer(selectedLayer.id, { width: v })} />
                    <SliderField label={en ? 'Height' : 'Tinggi'} value={selectedLayer.height} min={0.03} max={1} step={0.01} display={`${Math.round(selectedLayer.height * 100)}%`} onChange={(v) => onUpdateLayer(selectedLayer.id, { height: v })} />
                    <SliderField label={en ? 'Opacity' : 'Opasitas'} value={selectedLayer.opacity} min={0.05} max={1} step={0.01} display={`${Math.round(selectedLayer.opacity * 100)}%`} onChange={(v) => onUpdateLayer(selectedLayer.id, { opacity: v })} />
                    <SliderField label={en ? 'Rotation' : 'Rotasi'} value={selectedLayer.rotation} min={-180} max={180} step={1} display={`${Math.round(selectedLayer.rotation)}°`} onChange={(v) => onUpdateLayer(selectedLayer.id, { rotation: v })} />
                  </div>

                  {/* Type specific controls */}
                  {(selectedLayer.type === 'Text' || selectedLayer.type === 'Running Text') && (
                    <div className="space-y-2.5 pt-2 border-t border-white/10">
                      <textarea
                        rows={selectedLayer.type === 'Running Text' ? 2 : 2}
                        value={selectedLayer.detail}
                        onChange={(e) => onUpdateLayer(selectedLayer.id, { detail: e.target.value })}
                        placeholder={en ? 'Text content' : 'Isi teks'}
                        className="w-full bg-white/10 border border-white/10 rounded-lg px-2.5 py-1.5 text-xs text-white"
                      />
                      <SliderField label={en ? 'Size' : 'Ukuran'} value={selectedLayer.textSize} min={8} max={72} step={1} display={`${Math.round(selectedLayer.textSize)}px`} onChange={(v) => onUpdateLayer(selectedLayer.id, { textSize: v })} />
                      <div className="flex flex-wrap gap-1.5">
                        {COLOR_PALETTE.slice(0, 7).map((hex) => (
                          <button
                            key={hex}
                            type="button"
                            onClick={() => onUpdateLayer(selectedLayer.id, { textColor: hex })}
                            className={`w-5 h-5 rounded-full border ${selectedLayer.textColor === hex ? 'ring-2 ring-[var(--geo-accent)] border-white' : 'border-white/20'}`}
                            style={{ backgroundColor: hex }}
                          />
                        ))}
                      </div>
                      <div className="grid grid-cols-2 gap-1.5">
                        <ToggleRow label={en ? 'Bold' : 'Tebal'} checked={selectedLayer.textBold} onChange={(v) => onUpdateLayer(selectedLayer.id, { textBold: v })} />
                        <ToggleRow label={en ? 'Shadow' : 'Bayangan'} checked={selectedLayer.textShadow} onChange={(v) => onUpdateLayer(selectedLayer.id, { textShadow: v })} />
                      </div>
                      {selectedLayer.type === 'Running Text' && (
                        <>
                          <SliderField label={en ? 'Speed' : 'Kecepatan'} value={selectedLayer.scrollSpeed} min={10} max={100} step={1} display={`${Math.round(selectedLayer.scrollSpeed)}`} onChange={(v) => onUpdateLayer(selectedLayer.id, { scrollSpeed: v })} />
                          <div className="flex gap-1 p-0.5 bg-white/10 rounded-lg">
                            {['Kiri ke kanan', 'Kanan ke kiri'].map((dir) => (
                              <button
                                key={dir}
                                type="button"
                                onClick={() => onUpdateLayer(selectedLayer.id, { scrollDirection: dir })}
                                className={`flex-1 py-1 rounded text-[10px] font-medium ${selectedLayer.scrollDirection === dir ? 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]' : 'text-slate-300'}`}
                              >
                                {dir === 'Kiri ke kanan' ? 'L→R' : 'R→L'}
                              </button>
                            ))}
                          </div>
                        </>
                      )}
                    </div>
                  )}

                  {selectedLayer.type === 'LIVE Alert' && (
                    <div className="space-y-2.5 pt-2 border-t border-white/10">
                      <input
                        type="text"
                        value={selectedLayer.alertMessageTemplate}
                        onChange={(e) => onUpdateLayer(selectedLayer.id, { alertMessageTemplate: e.target.value })}
                        className="w-full bg-white/10 border border-white/10 rounded-lg px-2.5 py-1.5 text-[11px] font-mono text-white"
                      />
                      <SliderField label={en ? 'Duration' : 'Durasi'} value={selectedLayer.durationSeconds} min={1} max={15} step={0.5} display={`${selectedLayer.durationSeconds}s`} onChange={(v) => onUpdateLayer(selectedLayer.id, { durationSeconds: v })} />
                      <div className="grid grid-cols-2 gap-x-2 gap-y-0.5 text-[11px]">
                        <ToggleRow label="Gift" checked={selectedLayer.eventGift} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventGift: v })} />
                        <ToggleRow label="Combo" checked={selectedLayer.eventGiftCombo} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventGiftCombo: v })} />
                        <ToggleRow label="Follow" checked={selectedLayer.eventFollow} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventFollow: v })} />
                        <ToggleRow label="Like" checked={selectedLayer.eventLike} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventLike: v })} />
                        <ToggleRow label="Share" checked={selectedLayer.eventShare} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventShare: v })} />
                        <ToggleRow label="Comment" checked={selectedLayer.eventComment} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventComment: v })} />
                      </div>
                    </div>
                  )}

                  {selectedLayer.type === 'Music Widget' && (
                    <div className="space-y-2.5 pt-2 border-t border-white/10">
                      <select
                        value={selectedLayer.musicStyle}
                        onChange={(e) => onUpdateLayer(selectedLayer.id, { musicStyle: e.target.value })}
                        className="w-full bg-[#1B2332] border border-white/10 rounded-lg px-2.5 py-1.5 text-xs text-white"
                      >
                        {MUSIC_STYLES.map((style) => (
                          <option key={style} value={style}>
                            {style}
                          </option>
                        ))}
                      </select>
                      <div className="flex flex-wrap gap-1.5">
                        {COLOR_PALETTE.slice(0, 7).map((hex) => (
                          <button
                            key={hex}
                            type="button"
                            onClick={() => onUpdateLayer(selectedLayer.id, { musicAccentColor: hex })}
                            className={`w-5 h-5 rounded-full border ${selectedLayer.musicAccentColor === hex ? 'ring-2 ring-[var(--geo-accent)] border-white' : 'border-white/20'}`}
                            style={{ backgroundColor: hex }}
                          />
                        ))}
                      </div>
                      <div className="grid grid-cols-2 gap-x-2 gap-y-0.5 text-[11px]">
                        <ToggleRow label="Cover" checked={selectedLayer.musicShowCover} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowCover: v })} />
                        <ToggleRow label={en ? 'Title' : 'Judul'} checked={selectedLayer.musicShowTitle} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowTitle: v })} />
                        <ToggleRow label={en ? 'Artist' : 'Artis'} checked={selectedLayer.musicShowArtist} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowArtist: v })} />
                        <ToggleRow label="Req" checked={selectedLayer.musicShowRequester} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowRequester: v })} />
                        <ToggleRow label="Progress" checked={selectedLayer.musicShowProgress} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowProgress: v })} />
                      </div>
                      <SliderField label={en ? 'Queue' : 'Antrean'} value={selectedLayer.musicQueueCount} min={0} max={10} step={1} display={`${selectedLayer.musicQueueCount}`} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicQueueCount: Math.round(v) })} />
                    </div>
                  )}

                  {selectedLayer.type === 'Image / Logo' && (
                    <div className="space-y-2.5 pt-2 border-t border-white/10">
                      <input ref={fileInputRef} type="file" accept="image/*" className="hidden" onChange={handleImagePick} />
                      <button
                        type="button"
                        onClick={() => fileInputRef.current?.click()}
                        className="w-full py-2 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] font-semibold text-xs flex items-center justify-center gap-1.5"
                      >
                        <Upload className="w-3.5 h-3.5" />
                        {selectedLayer.detail ? (en ? 'Replace' : 'Ganti') : en ? 'Upload' : 'Upload'}
                      </button>
                      <div className="flex gap-1 p-0.5 bg-white/10 rounded-lg">
                        {['Fit', 'Fill', 'Crop'].map((fit) => (
                          <button key={fit} type="button" onClick={() => onUpdateLayer(selectedLayer.id, { imageFit: fit })} className={`flex-1 py-1 rounded text-[11px] ${selectedLayer.imageFit === fit ? 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] font-medium' : 'text-slate-300'}`}>
                            {fit}
                          </button>
                        ))}
                      </div>
                      <SliderField label="Radius" value={selectedLayer.cornerRadius} min={0} max={48} step={1} display={`${Math.round(selectedLayer.cornerRadius)}px`} onChange={(v) => onUpdateLayer(selectedLayer.id, { cornerRadius: v })} />
                    </div>
                  )}

                  {selectedLayer.type === 'Browser Source' && (
                    <div className="space-y-2.5 pt-2 border-t border-white/10">
                      <input
                        type="url"
                        value={selectedLayer.detail}
                        onChange={(e) => onUpdateLayer(selectedLayer.id, { detail: e.target.value })}
                        placeholder="https://tako.id/overlay/..."
                        className="w-full bg-white/10 border border-white/10 rounded-lg px-2.5 py-1.5 text-[11px] font-mono text-white"
                      />
                      <ToggleRow
                        label={en ? 'Transparent BG' : 'Latar transparan'}
                        checked={selectedLayer.webTransparentBackground}
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { webTransparentBackground: v })}
                      />
                      <div className="flex gap-1.5">
                        <button
                          type="button"
                          onClick={() =>
                            setInteractLayerId((cur) => (cur === selectedLayer.id ? -1 : selectedLayer.id))
                          }
                          className={`flex-1 py-1.5 rounded-lg text-xs font-medium transition-colors ${
                            interactLayerId === selectedLayer.id
                              ? 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]'
                              : 'bg-white/10 hover:bg-white/15 text-white'
                          }`}
                        >
                          {interactLayerId === selectedLayer.id
                            ? en
                              ? 'Done'
                              : 'Selesai'
                            : en
                              ? 'Interact'
                              : 'Interaksi'}
                        </button>
                        <button
                          type="button"
                          onClick={() =>
                            onUpdateLayer(selectedLayer.id, {
                              browserReloadToken: selectedLayer.browserReloadToken + 1,
                            })
                          }
                          className="flex-1 py-1.5 rounded-lg bg-white/10 hover:bg-white/15 flex items-center justify-center gap-1.5 text-xs"
                        >
                          <RefreshCw className="w-3.5 h-3.5" />
                          {en ? 'Reload' : 'Muat ulang'}
                        </button>
                      </div>
                      <p className="text-[10px] leading-relaxed text-slate-400">
                        {en
                          ? 'In ?mode=overlay output, border and WEB badge are hidden — Tako/Saweria alerts stay transparent until triggered.'
                          : 'Di output ?mode=overlay, garis & label WEB otomatis hilang — alert Tako/Saweria tetap transparan sampai ter-trigger.'}
                      </p>
                    </div>
                  )}

                  {selectedLayer.type === 'Shape / Panel' && (
                    <div className="space-y-2.5 pt-2 border-t border-white/10">
                      <div className="flex gap-1 p-0.5 bg-white/10 rounded-lg">
                        {['Solid', 'Gradient'].map((m) => (
                          <button key={m} type="button" onClick={() => onUpdateLayer(selectedLayer.id, { imageFit: m })} className={`flex-1 py-1 rounded text-[11px] ${selectedLayer.imageFit === m ? 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] font-medium' : 'text-slate-300'}`}>
                            {m}
                          </button>
                        ))}
                      </div>
                      <div className="grid grid-cols-2 gap-2">
                        <input type="color" value={selectedLayer.backgroundColor} onChange={(e) => onUpdateLayer(selectedLayer.id, { backgroundColor: e.target.value })} className="w-full h-7 rounded bg-transparent cursor-pointer" />
                        <input type="color" value={selectedLayer.gradientEndColor} onChange={(e) => onUpdateLayer(selectedLayer.id, { gradientEndColor: e.target.value })} className="w-full h-7 rounded bg-transparent cursor-pointer" />
                      </div>
                      <SliderField label="Radius" value={selectedLayer.cornerRadius} min={0} max={48} step={1} display={`${Math.round(selectedLayer.cornerRadius)}px`} onChange={(v) => onUpdateLayer(selectedLayer.id, { cornerRadius: v })} />
                      <SliderField label="Border" value={selectedLayer.borderWidth} min={0} max={12} step={1} display={`${Math.round(selectedLayer.borderWidth)}px`} onChange={(v) => onUpdateLayer(selectedLayer.id, { borderWidth: v })} />
                    </div>
                  )}
                </>
              )}
            </div>
          </aside>
        )}
      </div>

      {/* Dedicated non-overlapping bottom quick-action strip */}
      {selectedLayer && (
        <footer className="h-11 px-3 bg-[#101622] border-t border-white/10 flex items-center justify-between gap-2 shrink-0">
          <div className="flex items-center gap-2 min-w-0">
            <span className="text-[var(--geo-accent)] shrink-0">
              <LayerIcon type={selectedLayer.type} />
            </span>
            <span className="text-xs font-medium text-white truncate">
              {selectedLayer.type}
            </span>
            <span className="hidden sm:inline text-[11px] font-mono tabular-nums text-slate-400">
              X {Math.round(selectedLayer.x * 100)}% · Y {Math.round(selectedLayer.y * 100)}% · {Math.round(selectedLayer.width * 100)}×{Math.round(selectedLayer.height * 100)}%
            </span>
          </div>
          <div className="flex items-center gap-1 shrink-0">
            <button
              type="button"
              onClick={() => {
                setInspectorOpen((v) => !v);
                if (window.innerWidth < 768 && !inspectorOpen) setLayersOpen(false);
              }}
              className="px-2.5 py-1 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] text-[11px] font-semibold whitespace-nowrap"
            >
              {inspectorOpen ? (en ? 'Hide' : 'Tutup') : en ? 'Edit' : 'Atur'}
            </button>
            <button
              type="button"
              onClick={() => {
                onCheckpoint();
                onUpdateLayer(selectedLayer.id, { locked: !selectedLayer.locked });
              }}
              title={selectedLayer.locked ? 'Unlock' : 'Lock'}
              className="p-1.5 rounded-lg hover:bg-white/10 text-slate-200"
            >
              {selectedLayer.locked ? (
                <Lock className="w-3.5 h-3.5 text-[var(--geo-accent)]" />
              ) : (
                <Unlock className="w-3.5 h-3.5" />
              )}
            </button>
            <button
              type="button"
              disabled={isSelectedCapture}
              onClick={() => {
                onCheckpoint();
                onUpdateLayer(selectedLayer.id, { visible: !selectedLayer.visible });
              }}
              title="Toggle visibility"
              className="p-1.5 rounded-lg hover:bg-white/10 text-slate-200 disabled:opacity-30"
            >
              {selectedLayer.visible || isSelectedCapture ? (
                <Eye className="w-3.5 h-3.5" />
              ) : (
                <EyeOff className="w-3.5 h-3.5" />
              )}
            </button>
            <button
              type="button"
              onClick={() => onDuplicateLayer(selectedLayer.id)}
              title="Duplicate"
              className="p-1.5 rounded-lg hover:bg-white/10 text-slate-200"
            >
              <Copy className="w-3.5 h-3.5" />
            </button>
            <button
              type="button"
              onClick={() => onDeleteLayer(selectedLayer.id)}
              title="Delete"
              className="p-1.5 rounded-lg hover:bg-rose-500/20 text-rose-400"
            >
              <Trash2 className="w-3.5 h-3.5" />
            </button>
          </div>
        </footer>
      )}

      {/* Add Source Modal */}
      {showAddModal && (
        <Modal title={en ? 'Add to overlay' : 'Tambah sumber'} onClose={() => setShowAddModal(false)}>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 max-h-[60vh] overflow-y-auto">
            {SOURCE_TYPES.map((type) => (
              <button
                key={type}
                type="button"
                onClick={() => {
                  if (type === 'Browser Source') {
                    setBrowserUrl('https://');
                    setBrowserError('');
                    setShowAddModal(false);
                    setShowBrowserModal(true);
                  } else {
                    onCheckpoint();
                    onAddLayer(type);
                    setShowAddModal(false);
                  }
                }}
                className="flex items-start gap-2.5 p-2.5 rounded-lg bg-white/5 hover:bg-white/10 border border-white/10 text-left"
              >
                <div className="w-8 h-8 rounded-lg bg-[var(--geo-accent-soft)] text-[var(--geo-accent)] flex items-center justify-center shrink-0">
                  <LayerIcon type={type} />
                </div>
                <div className="min-w-0">
                  <div className="text-xs font-semibold text-white">
                    {type === 'Browser Source' ? 'Web Source' : type}
                  </div>
                  <div className="text-[10px] text-slate-400 line-clamp-2 mt-0.5">
                    {sourceDescription(type, language)}
                  </div>
                </div>
              </button>
            ))}
          </div>
        </Modal>
      )}

      {showBrowserModal && (
        <Modal title={en ? 'Add Browser Source' : 'Tambah Web Source'} onClose={() => setShowBrowserModal(false)}>
          <input type="url" value={browserUrl} onChange={(e) => { setBrowserUrl(e.target.value); setBrowserError(''); }} placeholder="https://..." className="w-full bg-white/10 border border-white/10 rounded-lg px-3 py-2 text-xs font-mono text-white mb-2" />
          {browserError && <p className="text-xs text-rose-400 mb-2">{browserError}</p>}
          <div className="flex justify-end gap-2 mt-3">
            <button type="button" onClick={() => setShowBrowserModal(false)} className="px-3 py-1.5 text-xs rounded-lg border border-white/15 text-slate-300">
              {en ? 'Cancel' : 'Batal'}
            </button>
            <button
              type="button"
              onClick={() => {
                const url = browserUrl.trim();
                if (!isValidHttpsSourceUrl(url)) {
                  setBrowserError(en ? 'Enter a valid HTTPS URL.' : 'Masukkan URL HTTPS yang valid.');
                  return;
                }
                onCheckpoint();
                onAddLayer(`Browser Source|${url}`);
                setShowBrowserModal(false);
              }}
              className="px-3 py-1.5 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]"
            >
              {en ? 'Add' : 'Tambah'}
            </button>
          </div>
        </Modal>
      )}

      {showTemplateModal && (
        <Modal title={en ? 'Template Library' : 'Template Bawaan'} onClose={() => setShowTemplateModal(false)}>
          <div className="space-y-1.5 max-h-[60vh] overflow-y-auto">
            {GEOZEN_TEMPLATES.map((tpl) => (
              <div key={tpl.name} className="flex items-center justify-between gap-3 p-2.5 rounded-lg bg-white/5 border border-white/10">
                <div className="min-w-0">
                  <div className="text-xs font-semibold text-white">{tpl.name}</div>
                  <div className="text-[11px] text-slate-400 truncate">{tpl.description}</div>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    onApplyTemplate(tpl.name, tpl.elements);
                    setShowTemplateModal(false);
                  }}
                  className="px-3 py-1.5 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] shrink-0"
                >
                  {en ? 'Apply' : 'Pakai'}
                </button>
              </div>
            ))}
          </div>
        </Modal>
      )}

      {showNewPresetModal && (
        <Modal title={en ? 'New preset' : 'Preset baru'} onClose={() => setShowNewPresetModal(false)}>
          <input type="text" value={presetNameInput} onChange={(e) => setPresetNameInput(e.target.value)} placeholder={en ? 'Preset name' : 'Nama preset'} className="w-full bg-white/10 border border-white/10 rounded-lg px-3 py-2 text-xs text-white" />
          <div className="flex justify-end gap-2 mt-3">
            <button type="button" onClick={() => setShowNewPresetModal(false)} className="px-3 py-1.5 text-xs rounded-lg border border-white/15 text-slate-300">{en ? 'Cancel' : 'Batal'}</button>
            <button type="button" onClick={() => { onCreatePreset(presetNameInput.trim() || `Preset ${presets.length + 1}`); setShowNewPresetModal(false); }} className="px-3 py-1.5 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]">{en ? 'Create' : 'Buat'}</button>
          </div>
        </Modal>
      )}

      {showRenameModal && (
        <Modal title={en ? 'Rename preset' : 'Ubah nama preset'} onClose={() => setShowRenameModal(false)}>
          <input type="text" value={presetNameInput} onChange={(e) => setPresetNameInput(e.target.value)} className="w-full bg-white/10 border border-white/10 rounded-lg px-3 py-2 text-xs text-white" />
          <div className="flex justify-end gap-2 mt-3">
            <button type="button" onClick={() => setShowRenameModal(false)} className="px-3 py-1.5 text-xs rounded-lg border border-white/15 text-slate-300">{en ? 'Cancel' : 'Batal'}</button>
            <button type="button" onClick={() => { if (presetNameInput.trim()) onRenamePreset(activePresetIndex, presetNameInput.trim()); setShowRenameModal(false); }} className="px-3 py-1.5 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]">{en ? 'Save' : 'Simpan'}</button>
          </div>
        </Modal>
      )}

      {showSizeModal && (
        <Modal title={en ? 'Canvas size' : 'Ukuran kanvas'} onClose={() => setShowSizeModal(false)}>
          <div className="grid grid-cols-2 gap-2 mb-2.5">
            <input type="number" value={sizeW} onChange={(e) => setSizeW(e.target.value)} className="bg-white/10 border border-white/10 rounded-lg px-3 py-1.5 font-mono text-xs text-white" />
            <input type="number" value={sizeH} onChange={(e) => setSizeH(e.target.value)} className="bg-white/10 border border-white/10 rounded-lg px-3 py-1.5 font-mono text-xs text-white" />
          </div>
          <div className="flex flex-wrap gap-1.5 mb-3">
            {[[1080, 1920], [720, 1280], [1920, 1080], [1280, 720]].map(([pw, ph]) => (
              <button key={`${pw}x${ph}`} type="button" onClick={() => { setSizeW(String(pw)); setSizeH(String(ph)); }} className="px-2 py-1 text-[11px] font-mono rounded border border-white/15 text-slate-300 hover:text-white">
                {pw}×{ph}
              </button>
            ))}
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setShowSizeModal(false)} className="px-3 py-1.5 text-xs rounded-lg border border-white/15 text-slate-300">{en ? 'Cancel' : 'Batal'}</button>
            <button type="button" onClick={() => { const nw = Number(sizeW); const nh = Number(sizeH); if (nw >= 240 && nw <= 7680 && nh >= 240 && nh <= 7680) { onCheckpoint(); onUpdatePresetSize(Math.round(nw), Math.round(nh)); setShowSizeModal(false); } }} className="px-3 py-1.5 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]">{en ? 'Apply' : 'Terapkan'}</button>
          </div>
        </Modal>
      )}
    </div>
  );
}

function SliderField({
  label,
  value,
  min,
  max,
  step,
  display,
  onChange,
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  step: number;
  display: string;
  onChange: (val: number) => void;
}) {
  return (
    <label className="block space-y-0.5">
      <div className="flex items-center justify-between text-[11px]">
        <span className="text-slate-400">{label}</span>
        <span className="font-mono tabular-nums text-white">{display}</span>
      </div>
      <input
        type="range"
        min={min}
        max={max}
        step={step}
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
        className="w-full geo-slider"
      />
    </label>
  );
}

function ToggleRow({
  label,
  checked,
  onChange,
}: {
  label: string;
  checked: boolean;
  onChange: (val: boolean) => void;
}) {
  return (
    <label className="flex items-center justify-between gap-2 py-0.5 cursor-pointer text-[11px]">
      <span className="text-slate-200">{label}</span>
      <input
        type="checkbox"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
        className="w-3.5 h-3.5 accent-[var(--geo-accent)] cursor-pointer"
      />
    </label>
  );
}

function Modal({
  title,
  onClose,
  children,
}: {
  title: string;
  onClose: () => void;
  children: React.ReactNode;
}) {
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4" onClick={onClose}>
      <div className="w-full max-w-md bg-[#141B29] border border-white/15 rounded-xl p-4 shadow-2xl" onClick={(e) => e.stopPropagation()}>
        <div className="flex items-center justify-between mb-3">
          <h3 className="text-sm font-semibold text-white">{title}</h3>
          <button type="button" onClick={onClose} className="p-1 text-slate-400 hover:text-white">
            <X className="w-4 h-4" />
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}
