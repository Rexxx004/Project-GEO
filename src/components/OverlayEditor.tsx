import React, { useMemo, useRef, useState } from 'react';
import {
  ArrowDown,
  ArrowUp,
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
  Square,
  Trash2,
  Type,
  Undo2,
  Unlock,
  Upload,
  Bell,
  SlidersHorizontal,
  Crosshair,
  AlignLeft,
} from 'lucide-react';
import type { Language, Layer, OverlayPreset, SongRequestItem } from '../types/geozen';
import { COLOR_PALETTE, GEOZEN_TEMPLATES, MUSIC_STYLES, SOURCE_TYPES, sourceDescription } from '../data/catalog';
import { isValidHttpsSourceUrl } from '../utils/validation';
import { OverlayPreviewCanvas } from './OverlayPreviewCanvas';

interface OverlayEditorProps {
  language: Language;
  presets: OverlayPreset[];
  activePresetIndex: number;
  outputPresetIndex: number;
  selectedLayerId: number;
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
      return <Monitor className="w-4 h-4" />;
    case 'Browser Source':
      return <Globe className="w-4 h-4" />;
    case 'Image / Logo':
      return <ImageIcon className="w-4 h-4" />;
    case 'Text':
      return <Type className="w-4 h-4" />;
    case 'Running Text':
      return <AlignLeft className="w-4 h-4" />;
    case 'LIVE Alert':
      return <Bell className="w-4 h-4" />;
    case 'Music Widget':
      return <Music2 className="w-4 h-4" />;
    default:
      return <Square className="w-4 h-4" />;
  }
}

export function OverlayEditor({
  language,
  presets,
  activePresetIndex,
  outputPresetIndex,
  selectedLayerId,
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

  const [editorTab, setEditorTab] = useState<'Canvas' | 'Layers' | 'Settings'>('Canvas');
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

  return (
    <div className="flex flex-col gap-5 h-full">
      {/* Preset & action bar */}
      <div className="bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3 min-w-0">
          <select
            aria-label={en ? 'Active overlay preset' : 'Preset overlay aktif'}
            value={activePresetIndex}
            onChange={(e) => onSelectPreset(Number(e.target.value))}
            className="bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 text-sm font-medium text-[var(--geo-text)] focus:outline-none focus:ring-2 focus:ring-[var(--geo-accent)]"
          >
            {presets.map((p, i) => (
              <option key={`${p.name}-${i}`} value={i}>
                {p.name}
                {i === outputPresetIndex ? (en ? ' (Output)' : ' (Output)') : ''}
              </option>
            ))}
          </select>

          <button
            type="button"
            onClick={() => {
              setSizeW(String(preset.width));
              setSizeH(String(preset.height));
              setShowSizeModal(true);
            }}
            className="px-2.5 py-1.5 text-xs font-mono tabular-nums rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)] hover:border-[var(--geo-accent)] transition-colors whitespace-nowrap shrink-0"
          >
            {preset.width} × {preset.height}
          </button>

          {activePresetIndex !== outputPresetIndex ? (
            <button
              type="button"
              onClick={() => onSetOutputPreset(activePresetIndex)}
              className="px-3 py-1.5 text-xs font-medium rounded-lg border border-[var(--geo-accent-border)] text-[var(--geo-accent)] hover:bg-[var(--geo-accent-soft)] transition-colors whitespace-nowrap shrink-0"
            >
              {en ? 'Set as Output' : 'Jadikan Output'}
            </button>
          ) : (
            <span className="text-xs text-[var(--geo-accent)] font-medium whitespace-nowrap shrink-0">
              {en ? 'Active Output' : 'Output Aktif'}
            </span>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={onUndo}
            disabled={!canUndo}
            title="Undo"
            className="p-2 rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)] disabled:opacity-35 transition-colors"
          >
            <Undo2 className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={onRedo}
            disabled={!canRedo}
            title="Redo"
            className="p-2 rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)] disabled:opacity-35 transition-colors"
          >
            <Redo2 className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => setShowTemplateModal(true)}
            className="flex items-center gap-1.5 px-3 py-2 text-xs font-medium rounded-lg border border-[var(--geo-border)] text-[var(--geo-text)] hover:border-[var(--geo-accent)] transition-colors whitespace-nowrap shrink-0"
          >
            <LayoutTemplate className="w-3.5 h-3.5" />
            {en ? 'Templates' : 'Template'}
          </button>
          <button
            type="button"
            onClick={() => {
              setPresetNameInput('');
              setShowNewPresetModal(true);
            }}
            className="px-3 py-2 text-xs font-medium rounded-lg border border-[var(--geo-border)] text-[var(--geo-text)] hover:border-[var(--geo-accent)] transition-colors whitespace-nowrap shrink-0"
          >
            {en ? 'New Preset' : 'Preset Baru'}
          </button>
          <button
            type="button"
            onClick={() => {
              setPresetNameInput(preset.name);
              setShowRenameModal(true);
            }}
            className="px-3 py-2 text-xs font-medium rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)] transition-colors whitespace-nowrap shrink-0"
          >
            {en ? 'Rename' : 'Ubah Nama'}
          </button>
          <button
            type="button"
            onClick={() => onDuplicatePreset(activePresetIndex)}
            title={en ? 'Duplicate preset' : 'Duplikat preset'}
            className="p-2 rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)] transition-colors"
          >
            <Copy className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => onDeletePreset(activePresetIndex)}
            disabled={presets.length <= 1}
            title={en ? 'Delete preset' : 'Hapus preset'}
            className="p-2 rounded-lg border border-[var(--geo-border)] text-rose-400 hover:bg-rose-500/10 disabled:opacity-35 transition-colors"
          >
            <Trash2 className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => setShowAddModal(true)}
            className="flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] hover:opacity-90 transition-opacity whitespace-nowrap shrink-0"
          >
            <Plus className="w-4 h-4" />
            {en ? 'Add Source' : 'Tambah Sumber'}
          </button>
        </div>
      </div>

      {/* Sub-navigation on smaller screens */}
      <div className="flex lg:hidden items-center gap-1 p-1 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-lg">
        {(['Canvas', 'Layers', 'Settings'] as const).map((tab) => {
          const Icon = tab === 'Canvas' ? Crosshair : tab === 'Layers' ? Layers : SlidersHorizontal;
          const active = editorTab === tab;
          return (
            <button
              key={tab}
              type="button"
              onClick={() => setEditorTab(tab)}
              className={`flex-1 flex items-center justify-center gap-1.5 px-3 py-2 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 ${
                active
                  ? 'bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]'
                  : 'text-[var(--geo-muted)] hover:text-[var(--geo-text)]'
              }`}
            >
              <Icon className="w-3.5 h-3.5" />
              {tab}
            </button>
          );
        })}
      </div>

      {/* Main 3-column desktop studio layout */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Layers panel */}
        <div
          className={`lg:col-span-3 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3 ${
            editorTab !== 'Layers' ? 'hidden lg:block' : 'block'
          }`}
        >
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-semibold text-[var(--geo-text)]">
              {en ? 'Layers' : 'Lapisan'}
            </h3>
            <span className="text-xs text-[var(--geo-muted)] tabular-nums">
              {preset.layers.length} {en ? 'items' : 'elemen'}
            </span>
          </div>

          {preset.layers.length === 0 ? (
            <div className="py-8 text-center text-xs text-[var(--geo-muted)]">
              {en ? 'No layers yet. Add a source to begin.' : 'Belum ada layer. Tambahkan sumber.'}
            </div>
          ) : (
            <div className="divide-y divide-[var(--geo-border)] max-h-[540px] overflow-y-auto -mx-2 px-2">
              {[...preset.layers].reverse().map((layer) => {
                const isSelected = layer.id === selectedLayerId;
                const isCapture = layer.type === 'Screen Capture' || layer.type === 'Game Capture';
                return (
                  <div
                    key={layer.id}
                    onClick={() => {
                      onSelectLayer(layer.id);
                      if (window.innerWidth < 1024) setEditorTab('Settings');
                    }}
                    className={`py-2.5 px-2 -mx-2 rounded-lg cursor-pointer transition-colors flex items-center gap-2.5 ${
                      isSelected ? 'bg-[var(--geo-accent-soft)]' : 'hover:bg-[var(--geo-surface-2)]'
                    }`}
                  >
                    <div
                      className={`shrink-0 ${
                        isSelected ? 'text-[var(--geo-accent)]' : 'text-[var(--geo-muted)]'
                      }`}
                    >
                      <LayerIcon type={layer.type} />
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="text-xs font-medium text-[var(--geo-text)] truncate">
                        {layer.type}
                      </div>
                      <div className="text-[11px] text-[var(--geo-muted)] truncate">
                        {layer.detail || (isCapture ? 'Full frame base' : 'Default')}
                      </div>
                    </div>
                    <div className="flex items-center gap-0.5 shrink-0">
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onMoveLayerOrder(layer.id, 'up');
                        }}
                        title={en ? 'Bring forward' : 'Naikkan'}
                        className="p-1 text-[var(--geo-muted)] hover:text-[var(--geo-text)]"
                      >
                        <ArrowUp className="w-3.5 h-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onMoveLayerOrder(layer.id, 'down');
                        }}
                        title={en ? 'Send backward' : 'Turunkan'}
                        className="p-1 text-[var(--geo-muted)] hover:text-[var(--geo-text)]"
                      >
                        <ArrowDown className="w-3.5 h-3.5" />
                      </button>
                      <button
                        type="button"
                        disabled={isCapture}
                        onClick={(e) => {
                          e.stopPropagation();
                          onCheckpoint();
                          onUpdateLayer(layer.id, { visible: !layer.visible });
                        }}
                        title={layer.visible ? 'Hide' : 'Show'}
                        className="p-1 text-[var(--geo-muted)] hover:text-[var(--geo-text)] disabled:opacity-30"
                      >
                        {layer.visible || isCapture ? (
                          <Eye className="w-3.5 h-3.5" />
                        ) : (
                          <EyeOff className="w-3.5 h-3.5" />
                        )}
                      </button>
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onCheckpoint();
                          onUpdateLayer(layer.id, { locked: !layer.locked });
                        }}
                        title={layer.locked ? 'Unlock' : 'Lock'}
                        className="p-1 text-[var(--geo-muted)] hover:text-[var(--geo-text)]"
                      >
                        {layer.locked ? (
                          <Lock className="w-3.5 h-3.5 text-[var(--geo-accent)]" />
                        ) : (
                          <Unlock className="w-3.5 h-3.5" />
                        )}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>

        {/* Interactive Canvas */}
        <div
          className={`lg:col-span-5 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-3 ${
            editorTab !== 'Canvas' ? 'hidden lg:block' : 'block'
          }`}
        >
          <div className="flex items-center justify-between text-xs text-[var(--geo-muted)]">
            <span className="font-semibold text-[var(--geo-text)] text-sm">
              {en ? 'Canvas' : 'Kanvas'}
            </span>
            <span>
              {en ? 'Drag unlocked layers to reposition' : 'Geser layer untuk memindahkan posisi'}
            </span>
          </div>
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
            onSelectLayer={onSelectLayer}
            onCheckpoint={onCheckpoint}
            onMoveLayer={(id, x, y) => onUpdateLayer(id, { x, y })}
            maxHeightClass="h-[520px]"
          />
        </div>

        {/* Element Inspector / Settings */}
        <div
          className={`lg:col-span-4 bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-4 space-y-4 max-h-[600px] overflow-y-auto ${
            editorTab !== 'Settings' ? 'hidden lg:block' : 'block'
          }`}
        >
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-semibold text-[var(--geo-text)]">
              {en ? 'Element Settings' : 'Pengaturan Elemen'}
            </h3>
            {selectedLayer && (
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  onClick={() => onDuplicateLayer(selectedLayer.id)}
                  title={en ? 'Duplicate layer' : 'Duplikat layer'}
                  className="p-1.5 rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)]"
                >
                  <Copy className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  onClick={() => onDeleteLayer(selectedLayer.id)}
                  title={en ? 'Delete layer' : 'Hapus layer'}
                  className="p-1.5 rounded-lg border border-[var(--geo-border)] text-rose-400 hover:bg-rose-500/10"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              </div>
            )}
          </div>

          {!selectedLayer ? (
            <div className="py-12 text-center text-xs text-[var(--geo-muted)]">
              {en
                ? 'Select a layer on the canvas or in the Layers panel to edit its properties.'
                : 'Pilih layer di kanvas atau panel Lapisan untuk mengatur propertinya.'}
            </div>
          ) : (
            <div className="space-y-4 text-xs">
              <div className="pb-3 border-b border-[var(--geo-border)] flex items-center gap-2">
                <LayerIcon type={selectedLayer.type} />
                <span className="font-semibold text-[var(--geo-text)] text-sm">
                  {selectedLayer.type}
                </span>
              </div>

              {/* Transform */}
              <div className="space-y-2.5">
                <div className="font-semibold text-[var(--geo-muted)]">
                  {en ? 'Transform' : 'Transformasi'}
                </div>
                <SliderField
                  label="X"
                  value={selectedLayer.x}
                  min={0}
                  max={0.96}
                  step={0.01}
                  display={`${Math.round(selectedLayer.x * 100)}%`}
                  onChange={(v) => onUpdateLayer(selectedLayer.id, { x: v })}
                />
                <SliderField
                  label="Y"
                  value={selectedLayer.y}
                  min={0}
                  max={0.96}
                  step={0.01}
                  display={`${Math.round(selectedLayer.y * 100)}%`}
                  onChange={(v) => onUpdateLayer(selectedLayer.id, { y: v })}
                />
                <SliderField
                  label={en ? 'Width' : 'Lebar'}
                  value={selectedLayer.width}
                  min={0.04}
                  max={1}
                  step={0.01}
                  display={`${Math.round(selectedLayer.width * 100)}%`}
                  onChange={(v) => onUpdateLayer(selectedLayer.id, { width: v })}
                />
                <SliderField
                  label={en ? 'Height' : 'Tinggi'}
                  value={selectedLayer.height}
                  min={0.03}
                  max={1}
                  step={0.01}
                  display={`${Math.round(selectedLayer.height * 100)}%`}
                  onChange={(v) => onUpdateLayer(selectedLayer.id, { height: v })}
                />
                <SliderField
                  label={en ? 'Opacity' : 'Opasitas'}
                  value={selectedLayer.opacity}
                  min={0.05}
                  max={1}
                  step={0.01}
                  display={`${Math.round(selectedLayer.opacity * 100)}%`}
                  onChange={(v) => onUpdateLayer(selectedLayer.id, { opacity: v })}
                />
                <SliderField
                  label={en ? 'Rotation' : 'Rotasi'}
                  value={selectedLayer.rotation}
                  min={-180}
                  max={180}
                  step={1}
                  display={`${Math.round(selectedLayer.rotation)}°`}
                  onChange={(v) => onUpdateLayer(selectedLayer.id, { rotation: v })}
                />
              </div>

              {/* Type-specific settings */}
              {(selectedLayer.type === 'Text' || selectedLayer.type === 'Running Text') && (
                <div className="space-y-3 pt-3 border-t border-[var(--geo-border)]">
                  <label className="block space-y-1">
                    <span className="text-[var(--geo-muted)]">
                      {selectedLayer.type === 'Running Text'
                        ? en
                          ? 'Scrolling text lines'
                          : 'Baris teks berjalan'
                        : en
                          ? 'Text content'
                          : 'Isi teks'}
                    </span>
                    <textarea
                      rows={selectedLayer.type === 'Running Text' ? 3 : 2}
                      value={selectedLayer.detail}
                      onChange={(e) => onUpdateLayer(selectedLayer.id, { detail: e.target.value })}
                      className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 text-xs text-[var(--geo-text)]"
                    />
                  </label>
                  <SliderField
                    label={en ? 'Text size' : 'Ukuran teks'}
                    value={selectedLayer.textSize}
                    min={8}
                    max={72}
                    step={1}
                    display={`${Math.round(selectedLayer.textSize)} px`}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { textSize: v })}
                  />
                  <div className="flex flex-wrap gap-1.5">
                    {COLOR_PALETTE.slice(0, 7).map((hex) => (
                      <button
                        key={hex}
                        type="button"
                        onClick={() => onUpdateLayer(selectedLayer.id, { textColor: hex })}
                        className={`w-6 h-6 rounded-full border ${
                          selectedLayer.textColor === hex
                            ? 'ring-2 ring-[var(--geo-accent)] border-white'
                            : 'border-[var(--geo-border)]'
                        }`}
                        style={{ backgroundColor: hex }}
                      />
                    ))}
                  </div>
                  <ToggleRow
                    label={en ? 'Bold' : 'Tebal'}
                    checked={selectedLayer.textBold}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { textBold: v })}
                  />
                  <ToggleRow
                    label={en ? 'Text shadow' : 'Bayangan teks'}
                    checked={selectedLayer.textShadow}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { textShadow: v })}
                  />
                  {selectedLayer.type === 'Text' && (
                    <div className="flex items-center gap-1 p-1 bg-[var(--geo-surface-2)] rounded-lg">
                      {['Kiri', 'Tengah', 'Kanan'].map((align) => (
                        <button
                          key={align}
                          type="button"
                          onClick={() => onUpdateLayer(selectedLayer.id, { textAlignment: align })}
                          className={`flex-1 py-1.5 rounded text-xs font-medium ${
                            selectedLayer.textAlignment === align
                              ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                              : 'text-[var(--geo-muted)]'
                          }`}
                        >
                          {align}
                        </button>
                      ))}
                    </div>
                  )}
                  {selectedLayer.type === 'Running Text' && (
                    <>
                      <SliderField
                        label={en ? 'Scroll speed' : 'Kecepatan gulir'}
                        value={selectedLayer.scrollSpeed}
                        min={10}
                        max={100}
                        step={1}
                        display={`${Math.round(selectedLayer.scrollSpeed)}`}
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { scrollSpeed: v })}
                      />
                      <div className="flex items-center gap-1 p-1 bg-[var(--geo-surface-2)] rounded-lg">
                        {['Kiri ke kanan', 'Kanan ke kiri'].map((dir) => (
                          <button
                            key={dir}
                            type="button"
                            onClick={() => onUpdateLayer(selectedLayer.id, { scrollDirection: dir })}
                            className={`flex-1 py-1.5 rounded text-[11px] font-medium ${
                              selectedLayer.scrollDirection === dir
                                ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                                : 'text-[var(--geo-muted)]'
                            }`}
                          >
                            {dir}
                          </button>
                        ))}
                      </div>
                      <label className="block space-y-1">
                        <span className="text-[var(--geo-muted)]">
                          {en ? 'Separator' : 'Pemisah'}
                        </span>
                        <input
                          type="text"
                          value={selectedLayer.marqueeSeparator}
                          onChange={(e) =>
                            onUpdateLayer(selectedLayer.id, { marqueeSeparator: e.target.value })
                          }
                          className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-2.5 py-1.5 text-xs text-[var(--geo-text)]"
                        />
                      </label>
                    </>
                  )}
                </div>
              )}

              {selectedLayer.type === 'LIVE Alert' && (
                <div className="space-y-3 pt-3 border-t border-[var(--geo-border)]">
                  <label className="block space-y-1">
                    <span className="text-[var(--geo-muted)]">
                      {en ? 'Alert template' : 'Template pesan alert'}
                    </span>
                    <input
                      type="text"
                      value={selectedLayer.alertMessageTemplate}
                      onChange={(e) =>
                        onUpdateLayer(selectedLayer.id, { alertMessageTemplate: e.target.value })
                      }
                      className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-2.5 py-1.5 text-xs text-[var(--geo-text)] font-mono"
                    />
                    <span className="text-[10px] text-[var(--geo-muted)]">
                      {'{username} · {event} · {gift} · {coins} · {comment}'}
                    </span>
                  </label>
                  <SliderField
                    label={en ? 'Duration' : 'Durasi tampil'}
                    value={selectedLayer.durationSeconds}
                    min={1}
                    max={15}
                    step={0.5}
                    display={`${selectedLayer.durationSeconds}s`}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { durationSeconds: v })}
                  />
                  <SliderField
                    label={en ? 'Min gift coins' : 'Minimum koin gift'}
                    value={selectedLayer.minimumGiftValue}
                    min={1}
                    max={500}
                    step={1}
                    display={`${Math.round(selectedLayer.minimumGiftValue)}`}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { minimumGiftValue: v })}
                  />
                  <div className="space-y-1.5">
                    <div className="text-[var(--geo-muted)] font-medium">
                      {en ? 'Enabled events' : 'Event yang diaktifkan'}
                    </div>
                    <div className="grid grid-cols-2 gap-x-3 gap-y-1">
                      <ToggleRow label="Gift" checked={selectedLayer.eventGift} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventGift: v })} />
                      <ToggleRow label="Gift Combo" checked={selectedLayer.eventGiftCombo} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventGiftCombo: v })} />
                      <ToggleRow label="Follow" checked={selectedLayer.eventFollow} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventFollow: v })} />
                      <ToggleRow label="Like" checked={selectedLayer.eventLike} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventLike: v })} />
                      <ToggleRow label="Share" checked={selectedLayer.eventShare} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventShare: v })} />
                      <ToggleRow label="Comment" checked={selectedLayer.eventComment} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventComment: v })} />
                      <ToggleRow label="Join" checked={selectedLayer.eventJoin} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventJoin: v })} />
                      <ToggleRow label="Subscribe" checked={selectedLayer.eventSubscribe} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventSubscribe: v })} />
                      <ToggleRow label="Question" checked={selectedLayer.eventQuestion} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventQuestion: v })} />
                      <ToggleRow label="Goal" checked={selectedLayer.eventGoal} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventGoal: v })} />
                    </div>
                  </div>
                </div>
              )}

              {selectedLayer.type === 'Music Widget' && (
                <div className="space-y-3 pt-3 border-t border-[var(--geo-border)]">
                  <label className="block space-y-1">
                    <span className="text-[var(--geo-muted)]">
                      {en ? 'Player style' : 'Desain player'}
                    </span>
                    <select
                      value={selectedLayer.musicStyle}
                      onChange={(e) => onUpdateLayer(selectedLayer.id, { musicStyle: e.target.value })}
                      className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-2.5 py-2 text-xs text-[var(--geo-text)]"
                    >
                      {MUSIC_STYLES.map((style) => (
                        <option key={style} value={style}>
                          {style}
                        </option>
                      ))}
                    </select>
                  </label>
                  <div className="flex flex-wrap gap-1.5">
                    {COLOR_PALETTE.slice(0, 7).map((hex) => (
                      <button
                        key={hex}
                        type="button"
                        onClick={() => onUpdateLayer(selectedLayer.id, { musicAccentColor: hex })}
                        className={`w-6 h-6 rounded-full border ${
                          selectedLayer.musicAccentColor === hex
                            ? 'ring-2 ring-[var(--geo-accent)] border-white'
                            : 'border-[var(--geo-border)]'
                        }`}
                        style={{ backgroundColor: hex }}
                      />
                    ))}
                  </div>
                  <ToggleRow label={en ? 'Show cover' : 'Tampilkan cover'} checked={selectedLayer.musicShowCover} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowCover: v })} />
                  <ToggleRow label={en ? 'Show title' : 'Tampilkan judul'} checked={selectedLayer.musicShowTitle} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowTitle: v })} />
                  <ToggleRow label={en ? 'Show artist' : 'Tampilkan artis'} checked={selectedLayer.musicShowArtist} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowArtist: v })} />
                  <ToggleRow label={en ? 'Show requester' : 'Tampilkan peminta'} checked={selectedLayer.musicShowRequester} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowRequester: v })} />
                  <ToggleRow label={en ? 'Show progress' : 'Tampilkan progres'} checked={selectedLayer.musicShowProgress} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowProgress: v })} />
                  <SliderField
                    label={en ? 'Queue count' : 'Jumlah antrean'}
                    value={selectedLayer.musicQueueCount}
                    min={0}
                    max={10}
                    step={1}
                    display={`${selectedLayer.musicQueueCount}`}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { musicQueueCount: Math.round(v) })}
                  />
                </div>
              )}

              {selectedLayer.type === 'Image / Logo' && (
                <div className="space-y-3 pt-3 border-t border-[var(--geo-border)]">
                  <input
                    ref={fileInputRef}
                    type="file"
                    accept="image/*"
                    className="hidden"
                    onChange={handleImagePick}
                  />
                  <button
                    type="button"
                    onClick={() => fileInputRef.current?.click()}
                    className="w-full flex items-center justify-center gap-2 px-3 py-2 rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] font-semibold text-xs"
                  >
                    <Upload className="w-3.5 h-3.5" />
                    {selectedLayer.detail
                      ? en
                        ? 'Replace image'
                        : 'Ganti gambar'
                      : en
                        ? 'Upload image'
                        : 'Pilih gambar'}
                  </button>
                  <div className="flex items-center gap-1 p-1 bg-[var(--geo-surface-2)] rounded-lg">
                    {['Fit', 'Fill', 'Crop'].map((fit) => (
                      <button
                        key={fit}
                        type="button"
                        onClick={() => onUpdateLayer(selectedLayer.id, { imageFit: fit })}
                        className={`flex-1 py-1.5 rounded text-xs font-medium ${
                          selectedLayer.imageFit === fit
                            ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                            : 'text-[var(--geo-muted)]'
                        }`}
                      >
                        {fit}
                      </button>
                    ))}
                  </div>
                  <SliderField
                    label={en ? 'Corner radius' : 'Radius sudut'}
                    value={selectedLayer.cornerRadius}
                    min={0}
                    max={48}
                    step={1}
                    display={`${Math.round(selectedLayer.cornerRadius)} px`}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { cornerRadius: v })}
                  />
                  <SliderField
                    label={en ? 'Border width' : 'Ketebalan border'}
                    value={selectedLayer.borderWidth}
                    min={0}
                    max={12}
                    step={1}
                    display={`${Math.round(selectedLayer.borderWidth)} px`}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { borderWidth: v })}
                  />
                </div>
              )}

              {selectedLayer.type === 'Browser Source' && (
                <div className="space-y-3 pt-3 border-t border-[var(--geo-border)]">
                  <label className="block space-y-1">
                    <span className="text-[var(--geo-muted)]">HTTPS URL</span>
                    <input
                      type="url"
                      value={selectedLayer.detail}
                      onChange={(e) => onUpdateLayer(selectedLayer.id, { detail: e.target.value })}
                      className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-2.5 py-2 text-xs font-mono text-[var(--geo-text)]"
                    />
                  </label>
                  <ToggleRow
                    label={en ? 'Transparent background' : 'Latar transparan'}
                    checked={selectedLayer.webTransparentBackground}
                    onChange={(v) =>
                      onUpdateLayer(selectedLayer.id, { webTransparentBackground: v })
                    }
                  />
                  <button
                    type="button"
                    onClick={() =>
                      onUpdateLayer(selectedLayer.id, {
                        browserReloadToken: selectedLayer.browserReloadToken + 1,
                      })
                    }
                    className="w-full flex items-center justify-center gap-1.5 px-3 py-2 rounded-lg border border-[var(--geo-border)] text-xs font-medium text-[var(--geo-text)] hover:border-[var(--geo-accent)]"
                  >
                    <RefreshCw className="w-3.5 h-3.5" />
                    {en ? 'Reload web source' : 'Muat ulang sumber web'}
                  </button>
                </div>
              )}

              {selectedLayer.type === 'Shape / Panel' && (
                <div className="space-y-3 pt-3 border-t border-[var(--geo-border)]">
                  <div className="flex items-center gap-1 p-1 bg-[var(--geo-surface-2)] rounded-lg">
                    {['Solid', 'Gradient'].map((mode) => (
                      <button
                        key={mode}
                        type="button"
                        onClick={() => onUpdateLayer(selectedLayer.id, { imageFit: mode })}
                        className={`flex-1 py-1.5 rounded text-xs font-medium ${
                          selectedLayer.imageFit === mode
                            ? 'bg-[var(--geo-surface)] text-[var(--geo-text)] shadow-sm'
                            : 'text-[var(--geo-muted)]'
                        }`}
                      >
                        {mode}
                      </button>
                    ))}
                  </div>
                  <div className="grid grid-cols-2 gap-2">
                    <label className="space-y-1">
                      <span className="text-[var(--geo-muted)]">{en ? 'Start color' : 'Warna awal'}</span>
                      <input
                        type="color"
                        value={selectedLayer.backgroundColor}
                        onChange={(e) =>
                          onUpdateLayer(selectedLayer.id, { backgroundColor: e.target.value })
                        }
                        className="w-full h-8 rounded cursor-pointer bg-transparent"
                      />
                    </label>
                    <label className="space-y-1">
                      <span className="text-[var(--geo-muted)]">{en ? 'End color' : 'Warna akhir'}</span>
                      <input
                        type="color"
                        value={selectedLayer.gradientEndColor}
                        onChange={(e) =>
                          onUpdateLayer(selectedLayer.id, { gradientEndColor: e.target.value })
                        }
                        className="w-full h-8 rounded cursor-pointer bg-transparent"
                      />
                    </label>
                  </div>
                  <SliderField
                    label={en ? 'Corner radius' : 'Radius sudut'}
                    value={selectedLayer.cornerRadius}
                    min={0}
                    max={48}
                    step={1}
                    display={`${Math.round(selectedLayer.cornerRadius)} px`}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { cornerRadius: v })}
                  />
                  <SliderField
                    label={en ? 'Border width' : 'Ketebalan border'}
                    value={selectedLayer.borderWidth}
                    min={0}
                    max={12}
                    step={1}
                    display={`${Math.round(selectedLayer.borderWidth)} px`}
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { borderWidth: v })}
                  />
                </div>
              )}

              {/* Layer state toggles */}
              <div className="space-y-2 pt-3 border-t border-[var(--geo-border)]">
                <ToggleRow
                  label={en ? 'Lock layer' : 'Kunci layer'}
                  checked={selectedLayer.locked}
                  onChange={(v) => {
                    onCheckpoint();
                    onUpdateLayer(selectedLayer.id, { locked: v });
                  }}
                />
                {selectedLayer.type !== 'Screen Capture' && selectedLayer.type !== 'Game Capture' && (
                  <ToggleRow
                    label={en ? 'Visible' : 'Tampilkan'}
                    checked={selectedLayer.visible}
                    onChange={(v) => {
                      onCheckpoint();
                      onUpdateLayer(selectedLayer.id, { visible: v });
                    }}
                  />
                )}
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Add Source Modal */}
      {showAddModal && (
        <Modal
          title={en ? 'Add to overlay' : 'Tambah ke overlay'}
          onClose={() => setShowAddModal(false)}
        >
          <p className="text-xs text-[var(--geo-muted)] mb-3">
            {en
              ? 'Choose a source, then position and customize it on the canvas.'
              : 'Pilih sumber, lalu atur posisi dan tampilannya di kanvas.'}
          </p>
          <div className="space-y-2 max-h-[60vh] overflow-y-auto">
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
                className="w-full flex items-center gap-3 p-3 rounded-lg bg-[var(--geo-surface-2)] hover:border-[var(--geo-accent)] border border-transparent transition-colors text-left"
              >
                <div className="w-9 h-9 rounded-lg bg-[var(--geo-accent-soft)] text-[var(--geo-accent)] flex items-center justify-center shrink-0">
                  <LayerIcon type={type} />
                </div>
                <div className="min-w-0 flex-1">
                  <div className="text-sm font-medium text-[var(--geo-text)]">
                    {type === 'Browser Source' ? 'Web Source' : type}
                  </div>
                  <div className="text-xs text-[var(--geo-muted)] truncate">
                    {sourceDescription(type, language)}
                  </div>
                </div>
              </button>
            ))}
          </div>
        </Modal>
      )}

      {/* Browser Source Modal */}
      {showBrowserModal && (
        <Modal
          title={en ? 'Add Browser Source' : 'Tambah Web Source'}
          onClose={() => setShowBrowserModal(false)}
        >
          <p className="text-xs text-[var(--geo-muted)] mb-3">
            {en
              ? 'Paste an HTTPS overlay URL from SociaBuzz or another widget provider.'
              : 'Tempel URL overlay HTTPS dari SociaBuzz atau layanan widget lain.'}
          </p>
          <input
            type="url"
            value={browserUrl}
            onChange={(e) => {
              setBrowserUrl(e.target.value);
              setBrowserError('');
            }}
            placeholder="https://..."
            className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 text-sm font-mono text-[var(--geo-text)] mb-2"
          />
          {browserError && <p className="text-xs text-rose-400 mb-3">{browserError}</p>}
          <div className="flex justify-end gap-2 mt-4">
            <button
              type="button"
              onClick={() => setShowBrowserModal(false)}
              className="px-4 py-2 text-xs font-medium rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)]"
            >
              {en ? 'Cancel' : 'Batal'}
            </button>
            <button
              type="button"
              onClick={() => {
                const url = browserUrl.trim();
                if (!isValidHttpsSourceUrl(url)) {
                  setBrowserError(
                    en
                      ? 'Enter a valid HTTPS URL with a host.'
                      : 'Masukkan URL HTTPS yang valid dan memiliki host.'
                  );
                  return;
                }
                onCheckpoint();
                onAddLayer(`Browser Source|${url}`);
                setShowBrowserModal(false);
              }}
              className="px-4 py-2 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]"
            >
              {en ? 'Add Source' : 'Tambah Sumber'}
            </button>
          </div>
        </Modal>
      )}

      {/* Templates Modal */}
      {showTemplateModal && (
        <Modal
          title="GEOZEN Template Library"
          onClose={() => setShowTemplateModal(false)}
        >
          <p className="text-xs text-[var(--geo-muted)] mb-3">
            {en
              ? 'Built-in templates that you can edit after applying.'
              : 'Template bawaan GEOZEN yang dapat diedit setelah diterapkan.'}
          </p>
          <div className="space-y-2 max-h-[60vh] overflow-y-auto">
            {GEOZEN_TEMPLATES.map((tpl) => (
              <div
                key={tpl.name}
                className="flex items-center justify-between gap-3 p-3 rounded-lg bg-[var(--geo-surface-2)]"
              >
                <div className="min-w-0">
                  <div className="text-sm font-semibold text-[var(--geo-text)]">{tpl.name}</div>
                  <div className="text-xs text-[var(--geo-muted)]">{tpl.description}</div>
                  <div className="text-[11px] text-[var(--geo-accent)] mt-0.5 tabular-nums">
                    {tpl.elements.length} {en ? 'elements' : 'elemen'}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    onApplyTemplate(tpl.name, tpl.elements);
                    setShowTemplateModal(false);
                  }}
                  className="px-3 py-1.5 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)] whitespace-nowrap shrink-0"
                >
                  {en ? 'Apply' : 'Pakai'}
                </button>
              </div>
            ))}
          </div>
        </Modal>
      )}

      {/* Create Preset Modal */}
      {showNewPresetModal && (
        <Modal
          title={en ? 'Create overlay preset' : 'Buat preset overlay'}
          onClose={() => setShowNewPresetModal(false)}
        >
          <input
            type="text"
            value={presetNameInput}
            onChange={(e) => setPresetNameInput(e.target.value)}
            placeholder={en ? 'Preset name' : 'Nama preset'}
            className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 text-sm text-[var(--geo-text)]"
          />
          <div className="flex justify-end gap-2 mt-4">
            <button
              type="button"
              onClick={() => setShowNewPresetModal(false)}
              className="px-4 py-2 text-xs font-medium rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)]"
            >
              {en ? 'Cancel' : 'Batal'}
            </button>
            <button
              type="button"
              onClick={() => {
                onCreatePreset(presetNameInput.trim() || `Preset ${presets.length + 1}`);
                setShowNewPresetModal(false);
              }}
              className="px-4 py-2 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]"
            >
              {en ? 'Create' : 'Buat'}
            </button>
          </div>
        </Modal>
      )}

      {/* Rename Preset Modal */}
      {showRenameModal && (
        <Modal
          title={en ? 'Rename preset' : 'Ubah nama preset'}
          onClose={() => setShowRenameModal(false)}
        >
          <input
            type="text"
            value={presetNameInput}
            onChange={(e) => setPresetNameInput(e.target.value)}
            className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 text-sm text-[var(--geo-text)]"
          />
          <div className="flex justify-end gap-2 mt-4">
            <button
              type="button"
              onClick={() => setShowRenameModal(false)}
              className="px-4 py-2 text-xs font-medium rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)]"
            >
              {en ? 'Cancel' : 'Batal'}
            </button>
            <button
              type="button"
              onClick={() => {
                if (presetNameInput.trim()) onRenamePreset(activePresetIndex, presetNameInput.trim());
                setShowRenameModal(false);
              }}
              className="px-4 py-2 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]"
            >
              {en ? 'Save' : 'Simpan'}
            </button>
          </div>
        </Modal>
      )}

      {/* Canvas Size Modal */}
      {showSizeModal && (
        <Modal
          title={en ? 'Canvas size' : 'Ukuran kanvas'}
          onClose={() => setShowSizeModal(false)}
        >
          <div className="grid grid-cols-2 gap-3 mb-3">
            <label className="space-y-1 text-xs">
              <span className="text-[var(--geo-muted)]">{en ? 'Width (px)' : 'Lebar (px)'}</span>
              <input
                type="number"
                value={sizeW}
                onChange={(e) => setSizeW(e.target.value)}
                className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 font-mono text-sm text-[var(--geo-text)]"
              />
            </label>
            <label className="space-y-1 text-xs">
              <span className="text-[var(--geo-muted)]">{en ? 'Height (px)' : 'Tinggi (px)'}</span>
              <input
                type="number"
                value={sizeH}
                onChange={(e) => setSizeH(e.target.value)}
                className="w-full bg-[var(--geo-surface-2)] border border-[var(--geo-border)] rounded-lg px-3 py-2 font-mono text-sm text-[var(--geo-text)]"
              />
            </label>
          </div>
          <div className="flex flex-wrap gap-2 mb-4">
            {[
              [1080, 1920],
              [720, 1280],
              [1920, 1080],
              [1280, 720],
            ].map(([pw, ph]) => (
              <button
                key={`${pw}x${ph}`}
                type="button"
                onClick={() => {
                  setSizeW(String(pw));
                  setSizeH(String(ph));
                }}
                className="px-2.5 py-1 text-xs font-mono rounded-md border border-[var(--geo-border)] text-[var(--geo-muted)] hover:text-[var(--geo-text)]"
              >
                {pw}×{ph}
              </button>
            ))}
          </div>
          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={() => setShowSizeModal(false)}
              className="px-4 py-2 text-xs font-medium rounded-lg border border-[var(--geo-border)] text-[var(--geo-muted)]"
            >
              {en ? 'Cancel' : 'Batal'}
            </button>
            <button
              type="button"
              onClick={() => {
                const nw = Number(sizeW);
                const nh = Number(sizeH);
                if (nw >= 240 && nw <= 7680 && nh >= 240 && nh <= 7680) {
                  onCheckpoint();
                  onUpdatePresetSize(Math.round(nw), Math.round(nh));
                  setShowSizeModal(false);
                }
              }}
              className="px-4 py-2 text-xs font-semibold rounded-lg bg-[var(--geo-accent)] text-[var(--geo-accent-fg)]"
            >
              {en ? 'Apply' : 'Terapkan'}
            </button>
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
    <label className="block space-y-1">
      <div className="flex items-center justify-between text-xs">
        <span className="text-[var(--geo-muted)]">{label}</span>
        <span className="font-mono tabular-nums text-[var(--geo-text)]">{display}</span>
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
    <label className="flex items-center justify-between gap-2 py-1 cursor-pointer">
      <span className="text-[var(--geo-text)]">{label}</span>
      <input
        type="checkbox"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
        className="w-4 h-4 accent-[var(--geo-accent)] rounded cursor-pointer"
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
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/65 p-4"
      onClick={onClose}
    >
      <div
        className="w-full max-w-md bg-[var(--geo-surface)] border border-[var(--geo-border)] rounded-xl p-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between mb-3">
          <h3 className="text-base font-semibold text-[var(--geo-text)]">{title}</h3>
          <button
            type="button"
            onClick={onClose}
            className="text-xs text-[var(--geo-muted)] hover:text-[var(--geo-text)]"
          >
            ✕
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}
