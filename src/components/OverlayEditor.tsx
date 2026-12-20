import React, { useEffect, useRef, useState } from 'react';
import {
  Activity,
  ArrowDown,
  ArrowUp,
  Bell,
  ChevronDown,
  ChevronUp,
  Clock,
  Crosshair,
  Download,
  Eye,
  EyeOff,
  FolderOpen,
  Frame,
  Globe,
  Image as ImageIcon,
  Layers,
  LayoutGrid,
  Lock,
  Maximize2,
  MessageCircle,
  MoreVertical,
  Music,
  Plus,
  QrCode,
  Redo2,
  Share2,
  Smartphone,
  Trash2,
  Trophy,
  Type,
  Undo2,
  Unlock,
  Upload,
  Video,
  X,
} from 'lucide-react';
import {
  COLOR_PALETTE,
  EditorSnapshot,
  GEOZEN_QRIS_PAYLOAD,
  LanguageCode,
  Layer,
  LiveChatMessage,
  OVERLAY_TEMPLATES,
  OverlayPreset,
  SOURCE_TYPES,
  SongRequest,
  getLayerTitle,
} from '../types';
import { normalizeLayer } from '../lib/storage';
import { LayerRenderer } from './LayerRenderer';

interface OverlayEditorProps {
  language?: LanguageCode;
  width: number;
  height: number;
  layers: Layer[];
  selectedId: number;
  testEvent: string;
  nowPlaying?: SongRequest | null;
  queueCount?: number;
  screenStream?: MediaStream | null;
  cameraStream?: MediaStream | null;
  musicProgress?: number;
  micLevel?: number;
  elapsedSeconds?: number;
  chatMessages?: LiveChatMessage[];
  presets: OverlayPreset[];
  activePresetIndex: number;
  outputPresetIndex: number;
  onSave: () => void;
  onRestore: (snapshot: EditorSnapshot) => void;
  onSelectPreset: (index: number) => void;
  onSetOutputPreset: (index: number) => void;
  onNewPreset: (name: string) => void;
  onRenamePreset: (index: number, name: string) => void;
  onDuplicatePreset: (index: number) => void;
  onDeletePreset: (index: number) => void;
  onImportPresets?: (presets: OverlayPreset[]) => void;
  onResolutionChange: (w: number, h: number) => void;
  onApplyTemplate: (name: string, elements: string[]) => void;
  onAddLayer: (source: string) => void;
  onSelectLayer: (id: number) => void;
  onUpdateLayer: (id: number, patch: Partial<Layer>) => void;
  onToggleLayer: (id: number) => void;
  onDeleteLayer: (id: number) => void;
  onReorderLayer: (id: number, delta: number) => void;
  onEditingChange: (editing: boolean) => void;
  onToast?: (msg: string) => void;
}

export function OverlayEditor({
  language = 'id',
  width,
  height,
  layers,
  selectedId,
  testEvent,
  nowPlaying = null,
  queueCount = 0,
  screenStream = null,
  cameraStream = null,
  musicProgress = 0,
  micLevel = 0,
  elapsedSeconds = 0,
  chatMessages = [],
  presets,
  activePresetIndex,
  outputPresetIndex,
  onSave,
  onRestore,
  onSelectPreset,
  onSetOutputPreset,
  onNewPreset,
  onRenamePreset,
  onDuplicatePreset,
  onDeletePreset,
  onImportPresets,
  onResolutionChange,
  onApplyTemplate,
  onAddLayer,
  onSelectLayer,
  onUpdateLayer,
  onToggleLayer,
  onDeleteLayer,
  onReorderLayer,
  onEditingChange,
  onToast,
}: OverlayEditorProps) {
  const en = language === 'en';
  const [editing, setEditing] = useState(false);
  const [editorTab, setEditorTab] = useState<'Canvas' | 'Layers' | 'Settings'>('Canvas');
  const [saveStatus, setSaveStatus] = useState('');
  const [showAddDialog, setShowAddDialog] = useState(false);
  const [showBrowserDialog, setShowBrowserDialog] = useState(false);
  const [browserUrl, setBrowserUrl] = useState('https://');
  const [showPresetDialog, setShowPresetDialog] = useState(false);
  const [presetName, setPresetName] = useState('');
  const [showTemplateDialog, setShowTemplateDialog] = useState(false);
  const [renameIndex, setRenameIndex] = useState<number | null>(null);
  const [renameText, setRenameText] = useState('');
  const [menuIndex, setMenuIndex] = useState<number | null>(null);
  const [showSizeDialog, setShowSizeDialog] = useState(false);
  const [widthInput, setWidthInput] = useState(String(width));
  const [heightInput, setHeightInput] = useState(String(height));

  const [undoStack, setUndoStack] = useState<EditorSnapshot[]>([]);
  const [redoStack, setRedoStack] = useState<EditorSnapshot[]>([]);

  const [showVerticalGuide, setShowVerticalGuide] = useState(false);
  const [showHorizontalGuide, setShowHorizontalGuide] = useState(false);
  const canvasRef = useRef<HTMLDivElement>(null);
  const imageInputRef = useRef<HTMLInputElement>(null);
  const importInputRef = useRef<HTMLInputElement>(null);
  const dragRef = useRef<{
    mode: 'move' | 'resize';
    id: number;
    startX: number;
    startY: number;
    originX: number;
    originY: number;
    layerW: number;
    layerH: number;
    rectW: number;
    rectH: number;
  } | null>(null);

  useEffect(() => {
    onEditingChange(editing);
    return () => onEditingChange(false);
  }, [editing, onEditingChange]);

  useEffect(() => {
    setUndoStack([]);
    setRedoStack([]);
  }, [activePresetIndex]);

  useEffect(() => {
    if (!saveStatus) return;
    const t = window.setTimeout(() => setSaveStatus(''), 2500);
    return () => window.clearTimeout(t);
  }, [saveStatus]);

  function captureSnapshot(): EditorSnapshot {
    return {
      width,
      height,
      layers: layers.map((l) => ({ ...l })),
    };
  }

  function checkpoint() {
    setUndoStack((prev) => [...prev.slice(-49), captureSnapshot()]);
    setRedoStack([]);
  }

  function undoEdit() {
    setUndoStack((prev) => {
      if (prev.length === 0) return prev;
      const last = prev[prev.length - 1];
      setRedoStack((r) => [...r, captureSnapshot()]);
      onRestore(last);
      return prev.slice(0, -1);
    });
  }

  function redoEdit() {
    setRedoStack((prev) => {
      if (prev.length === 0) return prev;
      const last = prev[prev.length - 1];
      setUndoStack((u) => [...u, captureSnapshot()]);
      onRestore(last);
      return prev.slice(0, -1);
    });
  }

  function handlePointerDown(e: React.PointerEvent, layer: Layer) {
    if (layer.locked || layer.type === 'Background') return;
    e.stopPropagation();
    const rect = canvasRef.current?.getBoundingClientRect();
    if (!rect || rect.width <= 0 || rect.height <= 0) return;

    onSelectLayer(layer.id);
    checkpoint();
    dragRef.current = {
      mode: 'move',
      id: layer.id,
      startX: e.clientX,
      startY: e.clientY,
      originX: layer.x,
      originY: layer.y,
      layerW: layer.width,
      layerH: layer.height,
      rectW: rect.width,
      rectH: rect.height,
    };
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  }

  function handleResizePointerDown(e: React.PointerEvent, layer: Layer) {
    if (layer.locked || layer.type === 'Background') return;
    e.stopPropagation();
    e.preventDefault();
    const rect = canvasRef.current?.getBoundingClientRect();
    if (!rect || rect.width <= 0 || rect.height <= 0) return;

    onSelectLayer(layer.id);
    checkpoint();
    dragRef.current = {
      mode: 'resize',
      id: layer.id,
      startX: e.clientX,
      startY: e.clientY,
      originX: layer.x,
      originY: layer.y,
      layerW: layer.width,
      layerH: layer.height,
      rectW: rect.width,
      rectH: rect.height,
    };
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  }

  function handlePointerMove(e: React.PointerEvent) {
    const drag = dragRef.current;
    if (!drag) return;
    const dx = (e.clientX - drag.startX) / drag.rectW;
    const dy = (e.clientY - drag.startY) / drag.rectH;

    if (drag.mode === 'resize') {
      const maxW = Math.max(0.05, 1 - drag.originX);
      const maxH = Math.max(0.03, 1 - drag.originY);
      const nextW = Math.max(0.05, Math.min(maxW, drag.layerW + dx));
      const nextH = Math.max(0.03, Math.min(maxH, drag.layerH + dy));
      setShowVerticalGuide(false);
      setShowHorizontalGuide(false);
      onUpdateLayer(drag.id, { width: nextW, height: nextH });
      return;
    }

    let proposedX = drag.originX + dx;
    let proposedY = drag.originY + dy;

    const snapV = Math.abs(proposedX + drag.layerW / 2 - 0.5) < 0.025;
    const snapH = Math.abs(proposedY + drag.layerH / 2 - 0.5) < 0.025;
    setShowVerticalGuide(snapV);
    setShowHorizontalGuide(snapH);

    if (snapV) proposedX = Math.max(0, (1 - drag.layerW) / 2);
    if (snapH) proposedY = Math.max(0, (1 - drag.layerH) / 2);

    const maxX = Math.max(0, 1 - drag.layerW);
    const maxY = Math.max(0, 1 - drag.layerH);
    onUpdateLayer(drag.id, {
      x: Math.max(0, Math.min(maxX, proposedX)),
      y: Math.max(0, Math.min(maxY, proposedY)),
    });
  }

  function handlePointerUp() {
    dragRef.current = null;
    setShowVerticalGuide(false);
    setShowHorizontalGuide(false);
  }

  function handleExportPresets() {
    try {
      const blob = new Blob([JSON.stringify(presets, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'geozen-presets.json';
      a.click();
      URL.revokeObjectURL(url);
      onToast?.(en ? 'Presets exported to geozen-presets.json.' : 'Preset diekspor ke geozen-presets.json.');
    } catch {
      onToast?.(en ? 'Failed to export presets.' : 'Gagal mengekspor preset.');
    }
  }

  function handleImportFile(file: File) {
    const reader = new FileReader();
    reader.onload = () => {
      try {
        const parsed: unknown = JSON.parse(String(reader.result || '[]'));
        if (!Array.isArray(parsed) || parsed.length === 0) {
          throw new Error('Invalid format');
        }
        let nextId = Date.now() % 1000000;
        const normalized: OverlayPreset[] = parsed
          .filter((item): item is Record<string, unknown> => Boolean(item && typeof item === 'object'))
          .map((p, idx) => ({
            name: typeof p.name === 'string' && p.name.trim() ? p.name.trim() : `Imported ${idx + 1}`,
            width: typeof p.width === 'number' && p.width >= 1 && p.width <= 7680 ? Math.round(p.width) : 1080,
            height: typeof p.height === 'number' && p.height >= 1 && p.height <= 7680 ? Math.round(p.height) : 1920,
            layers: Array.isArray(p.layers)
              ? p.layers
                  .filter((l): l is Partial<Layer> => Boolean(l && typeof l === 'object'))
                  .map((l) => normalizeLayer({ ...l, id: nextId++ }, nextId))
              : [],
          }));
        if (normalized.length === 0) {
          throw new Error('No valid presets found');
        }
        onImportPresets?.(normalized);
        onToast?.(
          en
            ? `Imported ${normalized.length} preset(s).`
            : `${normalized.length} preset berhasil diimpor.`
        );
      } catch {
        onToast?.(
          en
            ? 'Invalid JSON preset file.'
            : 'File JSON preset tidak valid.'
        );
      }
    };
    reader.readAsText(file);
  }

  // Keyboard shortcuts when editing full-screen canvas
  useEffect(() => {
    if (!editing) return;
    function onKeyDown(e: KeyboardEvent) {
      const target = e.target as HTMLElement | null;
      const tag = target?.tagName?.toLowerCase();
      const isTyping =
        tag === 'input' ||
        tag === 'textarea' ||
        tag === 'select' ||
        Boolean(target?.isContentEditable);

      if (e.key === 'Escape') {
        if (showAddDialog) setShowAddDialog(false);
        else if (showBrowserDialog) setShowBrowserDialog(false);
        else if (showPresetDialog) setShowPresetDialog(false);
        else if (showTemplateDialog) setShowTemplateDialog(false);
        else if (showSizeDialog) setShowSizeDialog(false);
        else if (renameIndex !== null) setRenameIndex(null);
        else if (menuIndex !== null) setMenuIndex(null);
        else setEditing(false);
        return;
      }

      if (isTyping) return;

      const mod = e.metaKey || e.ctrlKey;
      if (mod && e.key.toLowerCase() === 'z') {
        e.preventDefault();
        if (e.shiftKey) redoEdit();
        else undoEdit();
        return;
      }
      if (mod && e.key.toLowerCase() === 'y') {
        e.preventDefault();
        redoEdit();
        return;
      }

      const activeLayer = layers.find((l) => l.id === selectedId);
      if (!activeLayer || activeLayer.locked || activeLayer.type === 'Background') return;

      if (e.key === 'Delete' || e.key === 'Backspace') {
        e.preventDefault();
        checkpoint();
        onDeleteLayer(activeLayer.id);
        return;
      }

      const step = e.shiftKey ? 0.05 : 0.01;
      const maxX = Math.max(0, 1 - activeLayer.width);
      const maxY = Math.max(0, 1 - activeLayer.height);
      if (e.key === 'ArrowLeft') {
        e.preventDefault();
        checkpoint();
        onUpdateLayer(activeLayer.id, { x: Math.max(0, activeLayer.x - step) });
      } else if (e.key === 'ArrowRight') {
        e.preventDefault();
        checkpoint();
        onUpdateLayer(activeLayer.id, { x: Math.min(maxX, activeLayer.x + step) });
      } else if (e.key === 'ArrowUp') {
        e.preventDefault();
        checkpoint();
        onUpdateLayer(activeLayer.id, { y: Math.max(0, activeLayer.y - step) });
      } else if (e.key === 'ArrowDown') {
        e.preventDefault();
        checkpoint();
        onUpdateLayer(activeLayer.id, { y: Math.min(maxY, activeLayer.y + step) });
      }
    }

    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  const selectedLayer = layers.find((l) => l.id === selectedId) || null;
  const activePreset = presets[activePresetIndex];
  const ratio = width > 0 && height > 0 ? width / height : 9 / 16;

  // Preset Grid View
  if (!editing) {
    return (
      <div className="space-y-4">
        <input
          ref={importInputRef}
          type="file"
          accept="application/json,.json"
          className="hidden"
          onChange={(e) => {
            const file = e.target.files?.[0];
            if (file) handleImportFile(file);
            e.target.value = '';
          }}
        />
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-xl font-bold text-white">
              {en ? 'Overlay presets' : 'Preset overlay'}
            </h2>
            <p className="text-xs text-[#929DB0] mt-0.5">
              {en
                ? 'Select a preset to edit. Use the menu button for more options.'
                : 'Pilih preset untuk mengedit. Gunakan tombol menu untuk opsi lainnya.'}
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={handleExportPresets}
              className="flex items-center gap-1.5 px-3 py-2 rounded-xl bg-[#202938] text-xs font-semibold text-white hover:bg-[#30394A] transition-colors whitespace-nowrap"
            >
              <Download className="w-3.5 h-3.5 text-[#E0B15A]" />
              <span>{en ? 'Export' : 'Ekspor'}</span>
            </button>
            {onImportPresets && (
              <button
                type="button"
                onClick={() => importInputRef.current?.click()}
                className="flex items-center gap-1.5 px-3 py-2 rounded-xl bg-[#202938] text-xs font-semibold text-white hover:bg-[#30394A] transition-colors whitespace-nowrap"
              >
                <Upload className="w-3.5 h-3.5 text-[#E0B15A]" />
                <span>{en ? 'Import' : 'Impor'}</span>
              </button>
            )}
            <button
              type="button"
              onClick={() => setShowTemplateDialog(true)}
              className="flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#202938] text-xs font-semibold text-white hover:bg-[#30394A] transition-colors whitespace-nowrap"
            >
              <LayoutGrid className="w-4 h-4 text-[#E0B15A]" />
              <span>{en ? 'Library' : 'Template'}</span>
            </button>
            <button
              type="button"
              onClick={() => {
                setPresetName('');
                setShowPresetDialog(true);
              }}
              aria-label={en ? 'Create preset' : 'Buat preset'}
              className="p-2 rounded-xl bg-[#E0B15A] text-[#17130D] hover:bg-[#F3D18A] transition-colors"
            >
              <Plus className="w-4 h-4" />
            </button>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
          {presets.map((preset, i) => {
            const pRatio = Math.max(0.25, Math.min(4, preset.width / Math.max(1, preset.height)));
            return (
              <div
                key={`${preset.name}-${i}`}
                onClick={() => {
                  onSelectPreset(i);
                  setEditing(true);
                }}
                className={`rounded-2xl p-3.5 space-y-2.5 cursor-pointer transition-colors border ${
                  i === activePresetIndex
                    ? 'bg-[#30291D] border-[#E0B15A]/60'
                    : 'bg-[#171E2A] border-transparent hover:border-[#30394A]'
                }`}
              >
                <div className="w-full h-36 bg-[#070A10] rounded-xl p-2 flex items-center justify-center overflow-hidden">
                  <div
                    className="relative bg-[#1B2635] rounded-md h-full max-w-full overflow-hidden"
                    style={{ aspectRatio: `${pRatio}` }}
                  >
                    {preset.layers
                      .filter((l) => l.visible)
                      .map((layer) => (
                        <div
                          key={layer.id}
                          className="absolute bg-[#E0B15A]/90 rounded-[2px] px-1 py-0.5 text-[7px] font-bold text-[#17130D] leading-none whitespace-nowrap"
                          style={{
                            left: `${Math.max(0, Math.min(0.92, layer.x)) * 100}%`,
                            top: `${Math.max(0, Math.min(0.92, layer.y)) * 100}%`,
                          }}
                        >
                          {layer.type === 'Text'
                            ? 'TXT'
                            : layer.type === 'Browser Source'
                              ? 'WEB'
                              : layer.type === 'Camera'
                                ? 'CAM'
                                : layer.type === 'Screen Capture' || layer.type === 'Game Capture'
                                  ? 'GAME'
                                  : layer.type === 'Goal Bar'
                                    ? 'GOAL'
                                    : layer.type === 'Stream Timer'
                                      ? 'TIME'
                                      : layer.type === 'Live Chat'
                                        ? 'CHAT'
                                        : layer.type === 'QR Code'
                                          ? 'QR'
                                          : layer.type === 'Social Badge'
                                            ? 'SOC'
                                            : layer.type === 'Audio Visualizer'
                                              ? 'EQ'
                                              : layer.type === 'Frame Border'
                                                ? 'FRM'
                                                : layer.type === 'Music Widget'
                                                  ? 'MUS'
                                                  : layer.type === 'LIVE Alert'
                                                    ? 'ALR'
                                                    : 'OBJ'}
                        </div>
                      ))}
                    {preset.layers.length === 0 && (
                      <div className="absolute inset-0 flex items-center justify-center text-[9px] text-[#929DB0]">
                        EMPTY
                      </div>
                    )}
                  </div>
                </div>

                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <h3 className="text-sm font-semibold text-white truncate">{preset.name}</h3>
                    <p className="text-[11px] text-[#929DB0] tabular-nums">
                      {preset.width} × {preset.height} px · {preset.layers.length} overlay elements
                    </p>
                  </div>
                  <button
                    type="button"
                    aria-label="Preset options"
                    onClick={(e) => {
                      e.stopPropagation();
                      setMenuIndex(i);
                    }}
                    className="p-1.5 rounded-lg text-[#929DB0] hover:text-white hover:bg-[#202938]"
                  >
                    <MoreVertical className="w-4 h-4" />
                  </button>
                </div>

                <div className="flex items-center gap-3 text-[10px] font-bold">
                  {i === activePresetIndex && <span className="text-[#E0B15A]">EDITING</span>}
                  {i === outputPresetIndex && <span className="text-[#70D6A3]">OUTPUT</span>}
                </div>
              </div>
            );
          })}
        </div>

        {renderDialogs()}
      </div>
    );
  }

  function renderDialogs() {
    return (
      <>
        {menuIndex !== null && (
          <Modal onClose={() => setMenuIndex(null)} title={presets[menuIndex]?.name || 'Preset options'}>
            <div className="flex flex-col gap-1">
              <MenuAction
                onClick={() => {
                  onSetOutputPreset(menuIndex);
                  setMenuIndex(null);
                }}
              >
                Set as output preset
              </MenuAction>
              <MenuAction
                onClick={() => {
                  onSelectPreset(menuIndex);
                  setEditing(true);
                  setMenuIndex(null);
                }}
              >
                Edit preset
              </MenuAction>
              <MenuAction
                onClick={() => {
                  setRenameIndex(menuIndex);
                  setRenameText(presets[menuIndex]?.name || '');
                  setMenuIndex(null);
                }}
              >
                Rename
              </MenuAction>
              <MenuAction
                onClick={() => {
                  onDuplicatePreset(menuIndex);
                  setMenuIndex(null);
                }}
              >
                Duplicate
              </MenuAction>
              <MenuAction
                danger
                disabled={presets.length <= 1}
                onClick={() => {
                  onDeletePreset(menuIndex);
                  setMenuIndex(null);
                }}
              >
                Delete
              </MenuAction>
            </div>
          </Modal>
        )}

        {showPresetDialog && (
          <Modal onClose={() => setShowPresetDialog(false)} title="Create overlay preset">
            <div className="space-y-4">
              <input
                type="text"
                autoFocus
                value={presetName}
                onChange={(e) => setPresetName(e.target.value)}
                placeholder="Preset name"
                className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white focus:outline-none focus:border-[#E0B15A]"
              />
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setShowPresetDialog(false)}
                  className="px-4 py-2 text-xs font-semibold text-[#929DB0] hover:text-white"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={() => {
                    onNewPreset(presetName);
                    setShowPresetDialog(false);
                  }}
                  className="px-4 py-2 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold"
                >
                  Create
                </button>
              </div>
            </div>
          </Modal>
        )}

        {renameIndex !== null && (
          <Modal onClose={() => setRenameIndex(null)} title="Rename preset">
            <div className="space-y-4">
              <input
                type="text"
                autoFocus
                value={renameText}
                onChange={(e) => setRenameText(e.target.value)}
                placeholder="Preset name"
                className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white focus:outline-none focus:border-[#E0B15A]"
              />
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setRenameIndex(null)}
                  className="px-4 py-2 text-xs font-semibold text-[#929DB0] hover:text-white"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={() => {
                    if (renameText.trim()) onRenamePreset(renameIndex, renameText.trim());
                    setRenameIndex(null);
                  }}
                  className="px-4 py-2 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold"
                >
                  Save name
                </button>
              </div>
            </div>
          </Modal>
        )}

        {showTemplateDialog && (
          <Modal onClose={() => setShowTemplateDialog(false)} title="GEOZEN Template Library">
            <div className="space-y-3 max-h-[60vh] overflow-y-auto pr-1">
              <p className="text-[11px] text-[#929DB0]">
                Template bawaan GEOZEN · bisa diedit setelah ditambahkan.
              </p>
              {OVERLAY_TEMPLATES.map((tpl) => (
                <div
                  key={tpl.name}
                  className="bg-[#202938] rounded-xl p-3 flex items-center justify-between gap-3"
                >
                  <div className="min-w-0">
                    <p className="text-xs font-semibold text-white">{tpl.name}</p>
                    <p className="text-[11px] text-[#929DB0]">{tpl.description}</p>
                    <p className="text-[10px] text-[#E0B15A] font-medium mt-0.5 tabular-nums">
                      {tpl.elements.length} elemen
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => {
                      onApplyTemplate(tpl.name, tpl.elements);
                      setShowTemplateDialog(false);
                      setEditing(true);
                    }}
                    className="px-3.5 py-1.5 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold shrink-0"
                  >
                    Pakai
                  </button>
                </div>
              ))}
            </div>
          </Modal>
        )}

        {showSizeDialog && (
          <Modal onClose={() => setShowSizeDialog(false)} title="Canvas size">
            <div className="space-y-3">
              <div>
                <label className="block text-xs text-[#929DB0] mb-1">Width (px)</label>
                <input
                  type="text"
                  inputMode="numeric"
                  value={widthInput}
                  onChange={(e) => setWidthInput(e.target.value.replace(/\D/g, '').slice(0, 4))}
                  className="w-full px-3.5 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white tabular-nums"
                />
              </div>
              <div>
                <label className="block text-xs text-[#929DB0] mb-1">Height (px)</label>
                <input
                  type="text"
                  inputMode="numeric"
                  value={heightInput}
                  onChange={(e) => setHeightInput(e.target.value.replace(/\D/g, '').slice(0, 4))}
                  className="w-full px-3.5 py-2 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white tabular-nums"
                />
              </div>
              <div className="flex justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setShowSizeDialog(false)}
                  className="px-4 py-2 text-xs font-semibold text-[#929DB0] hover:text-white"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={() => {
                    const nw = Number.parseInt(widthInput, 10);
                    const nh = Number.parseInt(heightInput, 10);
                    if (nw >= 1 && nw <= 7680 && nh >= 1 && nh <= 7680) {
                      checkpoint();
                      onResolutionChange(nw, nh);
                      setShowSizeDialog(false);
                    }
                  }}
                  className="px-4 py-2 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold"
                >
                  Apply
                </button>
              </div>
            </div>
          </Modal>
        )}

        {showAddDialog && (
          <Modal onClose={() => setShowAddDialog(false)} title="Add overlay element">
            <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5">
              {SOURCE_TYPES.map((type) => (
                <button
                  key={type}
                  type="button"
                  onClick={() => {
                    if (type === 'Browser Source') {
                      setBrowserUrl('https://');
                      setShowAddDialog(false);
                      setShowBrowserDialog(true);
                    } else {
                      checkpoint();
                      onAddLayer(type);
                      setShowAddDialog(false);
                    }
                  }}
                  className="flex flex-col items-center justify-center gap-2 p-3.5 rounded-xl bg-[#202938] hover:bg-[#30394A] border border-transparent hover:border-[#E0B15A]/40 transition-colors"
                >
                  <SourceIcon type={type} className="w-5 h-5 text-[#E0B15A]" />
                  <span className="text-[11px] font-medium text-white text-center leading-tight">
                    {type === 'Browser Source' ? 'Web Source' : type}
                  </span>
                </button>
              ))}
            </div>
          </Modal>
        )}

        {showBrowserDialog && (
          <Modal onClose={() => setShowBrowserDialog(false)} title="Add Browser Source">
            <div className="space-y-3">
              <p className="text-xs text-[#929DB0]">
                Masukkan alamat HTTPS widget atau halaman web.
              </p>
              <input
                type="url"
                autoFocus
                value={browserUrl}
                onChange={(e) => setBrowserUrl(e.target.value)}
                placeholder="https://widget.example.com"
                className="w-full px-3.5 py-2.5 rounded-xl bg-[#0B0F16] border border-[#30394A] text-sm text-white font-mono"
              />
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setShowBrowserDialog(false)}
                  className="px-4 py-2 text-xs font-semibold text-[#929DB0] hover:text-white"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={() => {
                    if (browserUrl.trim().startsWith('https://')) {
                      checkpoint();
                      onAddLayer(`Browser Source|${browserUrl.trim()}`);
                      setShowBrowserDialog(false);
                    }
                  }}
                  className="px-4 py-2 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold"
                >
                  Add Source
                </button>
              </div>
            </div>
          </Modal>
        )}
      </>
    );
  }

  // Full-Screen Interactive Canvas Editor
  return (
    <div className="fixed inset-0 z-40 bg-[#070A10] flex flex-col">
      {/* Top Toolbar */}
      <div className="flex items-center gap-1 sm:gap-2 px-3 py-2 bg-[#171E2A] border-b border-white/10 shrink-0">
        <button
          type="button"
          onClick={() => setEditing(false)}
          aria-label="Exit editor"
          className="p-2 rounded-lg text-white hover:bg-[#202938]"
        >
          <X className="w-5 h-5" />
        </button>
        <div className="flex-1 min-w-0">
          <p className="text-sm font-bold text-white truncate">
            {activePreset?.name || 'Overlay editor'}
          </p>
          <p className="text-[10px] text-[#929DB0] tabular-nums">
            FULL CANVAS · {width} × {height}
          </p>
        </div>
        <button
          type="button"
          disabled={undoStack.length === 0}
          onClick={undoEdit}
          aria-label="Undo"
          className="p-2 rounded-lg text-white disabled:text-[#929DB0]/40 hover:bg-[#202938]"
        >
          <Undo2 className="w-4 h-4" />
        </button>
        <button
          type="button"
          disabled={redoStack.length === 0}
          onClick={redoEdit}
          aria-label="Redo"
          className="p-2 rounded-lg text-white disabled:text-[#929DB0]/40 hover:bg-[#202938]"
        >
          <Redo2 className="w-4 h-4" />
        </button>
        <button
          type="button"
          onClick={() => {
            checkpoint();
            setShowAddDialog(true);
          }}
          aria-label="Add element"
          className="p-2 rounded-lg text-white hover:bg-[#202938]"
        >
          <Plus className="w-4 h-4" />
        </button>
        <button
          type="button"
          onClick={() => {
            setWidthInput(String(width));
            setHeightInput(String(height));
            setShowSizeDialog(true);
          }}
          aria-label="Canvas size"
          className="p-2 rounded-lg text-[#E0B15A] hover:bg-[#202938]"
        >
          <Maximize2 className="w-4 h-4" />
        </button>
        <button
          type="button"
          onClick={() => {
            onSave();
            setSaveStatus(
              en ? 'Preset saved on this device.' : 'Preset berhasil disimpan di perangkat.'
            );
          }}
          className="px-3 py-1.5 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold hover:bg-[#F3D18A] whitespace-nowrap"
        >
          {en ? 'SAVE' : 'SIMPAN'}
        </button>
      </div>

      {/* Toast Save Status */}
      {saveStatus && (
        <div className="absolute top-14 left-1/2 -translate-x-1/2 z-50 bg-[#26372F] text-white text-xs px-4 py-2 rounded-lg shadow-lg border border-[#70D6A3]/40">
          {saveStatus}
        </div>
      )}

      {/* Workspace Area */}
      <div className="flex-1 min-h-0 flex flex-col lg:flex-row">
        {/* Canvas Stage */}
        <div
          className="flex-1 min-h-0 flex items-center justify-center p-4 overflow-hidden select-none"
          onPointerMove={handlePointerMove}
          onPointerUp={handlePointerUp}
          onPointerCancel={handlePointerUp}
        >
          <div
            ref={canvasRef}
            className="relative bg-[#1B2635] rounded-lg border border-[#E0B15A] overflow-hidden max-h-full max-w-full shadow-2xl"
            style={{
              aspectRatio: `${ratio}`,
              height: ratio <= 1 ? '100%' : 'auto',
              width: ratio > 1 ? '100%' : 'auto',
            }}
          >
            <span className="absolute top-1 left-1.5 text-[9px] text-[#929DB0] tabular-nums z-10 pointer-events-none">
              {width} × {height}
            </span>

            {[...layers].reverse().map((layer) => {
              if (!layer.visible) return null;
              const isBg = layer.type === 'Background';
              const isSelected = selectedId === layer.id;
              const borderRadius =
                layer.type === 'Camera' && layer.cameraShape === 'Circle'
                  ? '9999px'
                  : layer.type === 'Camera' && layer.cameraShape === 'Rounded'
                    ? '18px'
                    : layer.type === 'Image / Logo'
                      ? `${Math.max(0, Math.min(64, layer.cornerRadius))}px`
                      : '5px';

              return (
                <div
                  key={layer.id}
                  onPointerDown={(e) => handlePointerDown(e, layer)}
                  onClick={(e) => {
                    e.stopPropagation();
                    if (!layer.locked) {
                      onSelectLayer(layer.id);
                      setEditorTab('Settings');
                    }
                  }}
                  className={`absolute overflow-hidden ${
                    layer.locked || isBg ? 'cursor-default' : 'cursor-grab active:cursor-grabbing'
                  }`}
                  style={{
                    left: isBg ? '0%' : `${layer.x * 100}%`,
                    top: isBg ? '0%' : `${layer.y * 100}%`,
                    width: isBg ? '100%' : `${layer.width * 100}%`,
                    height: isBg ? '100%' : `${layer.height * 100}%`,
                    borderRadius: isBg ? '0px' : borderRadius,
                    opacity: layer.opacity,
                    transform: isBg
                      ? undefined
                      : `scale(${layer.scale}) rotate(${layer.rotation}deg)`,
                    border: isBg
                      ? 'none'
                      : layer.type === 'Image / Logo' && layer.borderWidth > 0
                        ? `${Math.min(12, layer.borderWidth)}px solid ${layer.borderColor}`
                        : `1px solid ${isSelected ? '#E0B15A' : 'rgba(255,255,255,0.6)'}`,
                    touchAction: 'none',
                  }}
                >
                  <LayerRenderer
                    layer={layer}
                    testEvent={testEvent}
                    nowPlaying={nowPlaying}
                    queueCount={queueCount}
                    screenStream={screenStream}
                    cameraStream={cameraStream}
                    musicProgress={musicProgress}
                    micLevel={micLevel}
                    elapsedSeconds={elapsedSeconds}
                    chatMessages={chatMessages}
                  />
                  {isSelected && !layer.locked && !isBg && (
                    <button
                      type="button"
                      aria-label={en ? 'Resize layer' : 'Ubah ukuran layer'}
                      onPointerDown={(e) => handleResizePointerDown(e, layer)}
                      onClick={(e) => e.stopPropagation()}
                      className="absolute bottom-0 right-0 w-4 h-4 bg-[#E0B15A] rounded-tl-md cursor-nwse-resize flex items-center justify-center z-20"
                      style={{ touchAction: 'none' }}
                    >
                      <span className="w-1.5 h-1.5 border-r-2 border-b-2 border-[#17130D]" />
                    </button>
                  )}
                </div>
              );
            })}

            {showVerticalGuide && (
              <div className="absolute top-0 bottom-0 left-1/2 -translate-x-1/2 w-px bg-[#FFC857] pointer-events-none z-20" />
            )}
            {showHorizontalGuide && (
              <div className="absolute left-0 right-0 top-1/2 -translate-y-1/2 h-px bg-[#FFC857] pointer-events-none z-20" />
            )}
            {layers.length === 0 && (
              <div className="absolute inset-0 flex items-center justify-center text-xs text-[#929DB0] pointer-events-none">
                {en ? 'Tap + to add overlay elements' : 'Tekan + untuk menambah elemen overlay'}
              </div>
            )}
          </div>
        </div>

        {/* Drawer Panel (Layers / Settings) */}
        {editorTab !== 'Canvas' && (
          <aside className="w-full lg:w-96 max-h-[42vh] lg:max-h-none bg-[#171E2A] border-t lg:border-t-0 lg:border-l border-white/10 overflow-y-auto p-3.5 space-y-3 shrink-0">
            <div className="flex items-center justify-between">
              <p className="text-[11px] font-bold tracking-wider text-[#E0B15A]">
                {editorTab === 'Layers'
                  ? en ? 'LAYER MANAGER' : 'KELOLA LAYER'
                  : en ? 'LAYER SETTINGS' : 'PENGATURAN LAYER'}
              </p>
              <button
                type="button"
                onClick={() => setEditorTab('Canvas')}
                className="text-xs font-semibold text-[#929DB0] hover:text-white"
              >
                {en ? 'Close' : 'Tutup'}
              </button>
            </div>

            {editorTab === 'Layers' ? (
              <div className="space-y-1.5">
                {layers.map((layer, i) => (
                  <div
                    key={layer.id}
                    onClick={() => {
                      onSelectLayer(layer.id);
                      setEditorTab('Settings');
                    }}
                    className={`flex items-center gap-1.5 p-2 rounded-xl cursor-pointer transition-colors ${
                      selectedId === layer.id ? 'bg-[#3A3020]' : 'bg-[#202938] hover:bg-[#2a3446]'
                    }`}
                  >
                    <SourceIcon type={layer.type} className="w-4 h-4 text-[#E0B15A] shrink-0" />
                    <div className="flex-1 min-w-0">
                      <p className="text-xs font-medium text-white truncate">{layer.type}</p>
                      <p className="text-[10px] text-[#929DB0] truncate">
                        {getLayerTitle(layer)}
                      </p>
                    </div>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        checkpoint();
                        onUpdateLayer(layer.id, { locked: !layer.locked });
                      }}
                      className="p-1 text-[#E0B15A]"
                      aria-label="Lock layer"
                    >
                      {layer.locked ? <Lock className="w-3.5 h-3.5" /> : <Unlock className="w-3.5 h-3.5" />}
                    </button>
                    <button
                      type="button"
                      disabled={i === 0}
                      onClick={(e) => {
                        e.stopPropagation();
                        checkpoint();
                        onReorderLayer(layer.id, -1);
                      }}
                      className="p-1 text-[#929DB0] disabled:opacity-30"
                      aria-label="Move layer up"
                    >
                      <ArrowUp className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      disabled={i === layers.length - 1}
                      onClick={(e) => {
                        e.stopPropagation();
                        checkpoint();
                        onReorderLayer(layer.id, 1);
                      }}
                      className="p-1 text-[#929DB0] disabled:opacity-30"
                      aria-label="Move layer down"
                    >
                      <ArrowDown className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        checkpoint();
                        onToggleLayer(layer.id);
                      }}
                      className="p-1 text-[#929DB0]"
                      aria-label="Toggle visibility"
                    >
                      {layer.visible ? <Eye className="w-3.5 h-3.5" /> : <EyeOff className="w-3.5 h-3.5" />}
                    </button>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        checkpoint();
                        onDeleteLayer(layer.id);
                      }}
                      className={`p-1 ${layer.locked ? 'text-[#929DB0]' : 'text-[#FF8585]'}`}
                      aria-label="Delete layer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ))}
                {layers.length === 0 && (
                  <p className="text-xs text-[#929DB0]">
                    Belum ada layer. Tekan + untuk menambahkan.
                  </p>
                )}
              </div>
            ) : !selectedLayer ? (
              <p className="text-xs text-[#929DB0]">Pilih layer dari tab Layers.</p>
            ) : (
              <div className="space-y-3">
                <p className="text-xs font-bold text-[#E0B15A]">
                  {selectedLayer.type.toUpperCase()}
                </p>

                <input
                  ref={imageInputRef}
                  type="file"
                  accept="image/*"
                  className="hidden"
                  onChange={(e) => {
                    const file = e.target.files?.[0];
                    if (!file || !selectedLayer) return;
                    const reader = new FileReader();
                    reader.onload = () => {
                      if (typeof reader.result === 'string') {
                        checkpoint();
                        onUpdateLayer(selectedLayer.id, { detail: reader.result });
                      }
                    };
                    reader.readAsDataURL(file);
                    e.target.value = '';
                  }}
                />

                {['Text', 'Running Text', 'Browser Source'].includes(selectedLayer.type) && (
                  <SettingsGroup title="Konten" description="Atur isi utama overlay yang dipilih.">
                    <label className="block text-[11px] text-[#929DB0] mb-1">
                      {selectedLayer.type === 'Browser Source'
                        ? 'HTTPS URL'
                        : selectedLayer.type === 'Running Text'
                          ? 'Isi running text'
                          : 'Isi teks'}
                    </label>
                    {selectedLayer.type === 'Browser Source' ? (
                      <input
                        type="url"
                        value={selectedLayer.detail}
                        onChange={(e) =>
                          onUpdateLayer(selectedLayer.id, { detail: e.target.value })
                        }
                        className="w-full px-3 py-2 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono"
                      />
                    ) : (
                      <textarea
                        rows={2}
                        value={selectedLayer.detail}
                        onChange={(e) =>
                          onUpdateLayer(selectedLayer.id, { detail: e.target.value })
                        }
                        className="w-full px-3 py-2 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white"
                      />
                    )}
                  </SettingsGroup>
                )}

                <SettingsGroup
                  title="Posisi & Ukuran"
                  description="Nilai memakai persentase canvas output."
                >
                  <SliderControl
                    label="Position X"
                    value={selectedLayer.x}
                    min={0}
                    max={0.95}
                    step={0.01}
                    suffix="%"
                    asPercent
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { x: v })}
                  />
                  <SliderControl
                    label="Position Y"
                    value={selectedLayer.y}
                    min={0}
                    max={0.95}
                    step={0.01}
                    suffix="%"
                    asPercent
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { y: v })}
                  />
                  <SliderControl
                    label="Width"
                    value={selectedLayer.width}
                    min={0.05}
                    max={1}
                    step={0.01}
                    suffix="%"
                    asPercent
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { width: v })}
                  />
                  <SliderControl
                    label="Height"
                    value={selectedLayer.height}
                    min={0.03}
                    max={1}
                    step={0.01}
                    suffix="%"
                    asPercent
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { height: v })}
                  />
                  {!['Screen Capture', 'Game Capture'].includes(selectedLayer.type) && (
                    <>
                      <SliderControl
                        label="Scale"
                        value={selectedLayer.scale}
                        min={0.25}
                        max={3}
                        step={0.05}
                        suffix="×"
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { scale: v })}
                      />
                      <SliderControl
                        label="Rotation"
                        value={selectedLayer.rotation}
                        min={-180}
                        max={180}
                        step={1}
                        suffix="°"
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { rotation: v })}
                      />
                    </>
                  )}
                  <SliderControl
                    label="Opacity"
                    value={selectedLayer.opacity}
                    min={0}
                    max={1}
                    step={0.01}
                    suffix="%"
                    asPercent
                    onChange={(v) => onUpdateLayer(selectedLayer.id, { opacity: v })}
                  />
                  <div className="grid grid-cols-2 gap-1.5 pt-1">
                    <button
                      type="button"
                      onClick={() => {
                        checkpoint();
                        onUpdateLayer(selectedLayer.id, {
                          x: Math.max(0, (1 - selectedLayer.width) / 2),
                        });
                      }}
                      className="py-1.5 px-2 rounded-lg border border-[#30394A] text-[10px] font-semibold text-white hover:border-[#E0B15A]"
                    >
                      Tengah horizontal
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        checkpoint();
                        onUpdateLayer(selectedLayer.id, {
                          y: Math.max(0, (1 - selectedLayer.height) / 2),
                        });
                      }}
                      className="py-1.5 px-2 rounded-lg border border-[#30394A] text-[10px] font-semibold text-white hover:border-[#E0B15A]"
                    >
                      Tengah vertikal
                    </button>
                  </div>
                  <button
                    type="button"
                    onClick={() => {
                      checkpoint();
                      onUpdateLayer(selectedLayer.id, {
                        x: Math.max(0, (1 - selectedLayer.width) / 2),
                        y: Math.max(0, (1 - selectedLayer.height) / 2),
                      });
                    }}
                    className="w-full flex items-center justify-center gap-1.5 py-2 rounded-lg border border-[#30394A] text-[11px] font-semibold text-[#E0B15A] hover:bg-[#30291D]"
                  >
                    <Crosshair className="w-3.5 h-3.5" />
                    <span>Posisikan di tengah canvas</span>
                  </button>
                </SettingsGroup>

                {selectedLayer.type === 'Text' && (
                  <SettingsGroup title="Tipografi" description="Pengaturan khusus teks.">
                    <SliderControl
                      label="Ukuran teks"
                      value={selectedLayer.textSize}
                      min={8}
                      max={96}
                      step={1}
                      suffix="px"
                      onChange={(v) => onUpdateLayer(selectedLayer.id, { textSize: v })}
                    />
                    <ColorPalette
                      title="Warna teks"
                      selected={selectedLayer.textColor}
                      onSelect={(hex) => onUpdateLayer(selectedLayer.id, { textColor: hex })}
                    />
                    <SelectRow
                      label="Jenis font"
                      value={selectedLayer.fontFamily}
                      options={['Default', 'Serif', 'Monospace', 'Sans Serif']}
                      onChange={(v) => onUpdateLayer(selectedLayer.id, { fontFamily: v })}
                    />
                    <SelectRow
                      label="Perataan"
                      value={selectedLayer.textAlignment}
                      options={['Kiri', 'Tengah', 'Kanan']}
                      onChange={(v) => onUpdateLayer(selectedLayer.id, { textAlignment: v })}
                    />
                    <SwitchRow
                      label="Teks tebal"
                      checked={selectedLayer.textBold}
                      onChange={(v) => onUpdateLayer(selectedLayer.id, { textBold: v })}
                    />
                    <SwitchRow
                      label="Outline"
                      checked={selectedLayer.textOutline}
                      onChange={(v) => onUpdateLayer(selectedLayer.id, { textOutline: v })}
                    />
                    <SwitchRow
                      label="Bayangan"
                      checked={selectedLayer.textShadow}
                      onChange={(v) => onUpdateLayer(selectedLayer.id, { textShadow: v })}
                    />
                    <SwitchRow
                      label="Latar belakang teks"
                      checked={selectedLayer.textBgEnabled}
                      onChange={(v) => onUpdateLayer(selectedLayer.id, { textBgEnabled: v })}
                    />
                    {selectedLayer.textBgEnabled && (
                      <ColorPalette
                        title="Warna latar teks"
                        selected={selectedLayer.textBgColor}
                        onSelect={(hex) => onUpdateLayer(selectedLayer.id, { textBgColor: hex })}
                      />
                    )}
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Running Text' && (
                  <>
                    <SettingsGroup title="Tampilan Teks" description="Atur gaya tulisan berjalan.">
                      <SliderControl
                        label="Ukuran teks"
                        value={selectedLayer.textSize}
                        min={8}
                        max={96}
                        step={1}
                        suffix="px"
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { textSize: v })}
                      />
                      <ColorPalette
                        title="Warna teks"
                        selected={selectedLayer.textColor}
                        onSelect={(hex) => onUpdateLayer(selectedLayer.id, { textColor: hex })}
                      />
                      <SelectRow
                        label="Jenis font"
                        value={selectedLayer.fontFamily}
                        options={['Default', 'Serif', 'Monospace', 'Sans Serif']}
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { fontFamily: v })}
                      />
                      <SwitchRow
                        label="Teks tebal"
                        checked={selectedLayer.textBold}
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { textBold: v })}
                      />
                      <div>
                        <label className="block text-[11px] text-[#929DB0] mb-1">
                          Pemisah antarbaris
                        </label>
                        <input
                          type="text"
                          value={selectedLayer.marqueeSeparator}
                          onChange={(e) =>
                            onUpdateLayer(selectedLayer.id, { marqueeSeparator: e.target.value })
                          }
                          className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white"
                        />
                      </div>
                    </SettingsGroup>
                    <SettingsGroup title="Gerakan" description="Atur arah dan kecepatan.">
                      <SliderControl
                        label="Kecepatan"
                        value={selectedLayer.scrollSpeed}
                        min={1}
                        max={100}
                        step={1}
                        suffix="%"
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { scrollSpeed: v })}
                      />
                      <SelectRow
                        label="Arah gerak"
                        value={selectedLayer.scrollDirection}
                        options={[
                          'Kiri ke kanan',
                          'Kanan ke kiri',
                          'Atas ke bawah',
                          'Bawah ke atas',
                          'Diam',
                        ]}
                        onChange={(v) => onUpdateLayer(selectedLayer.id, { scrollDirection: v })}
                      />
                    </SettingsGroup>
                  </>
                )}

                {selectedLayer.type === 'LIVE Alert' && (
                  <>
                    <SettingsGroup
                      title="Jenis Event"
                      description="Pilih event yang boleh memicu alert."
                    >
                      <SwitchRow label="Gift / Coins" checked={selectedLayer.eventGift} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventGift: v })} />
                      <SwitchRow label="Follower baru" checked={selectedLayer.eventFollow} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventFollow: v })} />
                      <SwitchRow label="Like" checked={selectedLayer.eventLike} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventLike: v })} />
                      <SwitchRow label="Share" checked={selectedLayer.eventShare} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventShare: v })} />
                      <SwitchRow label="Comment" checked={selectedLayer.eventComment} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventComment: v })} />
                      <SwitchRow label="Join LIVE" checked={selectedLayer.eventJoin} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventJoin: v })} />
                      <SwitchRow label="Gift streak / combo" checked={selectedLayer.eventGiftCombo} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventGiftCombo: v })} />
                      <SwitchRow label="Subscription" checked={selectedLayer.eventSubscribe} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventSubscribe: v })} />
                      <SwitchRow label="Pertanyaan LIVE" checked={selectedLayer.eventQuestion} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventQuestion: v })} />
                      <SwitchRow label="Emote / Sticker" checked={selectedLayer.eventEmote} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventEmote: v })} />
                      <SwitchRow label="Goal / Target" checked={selectedLayer.eventGoal} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventGoal: v })} />
                      <SwitchRow label="Fan Club / Badge" checked={selectedLayer.eventFanClub} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventFanClub: v })} />
                      <SwitchRow label="PK / Battle" checked={selectedLayer.eventBattle} onChange={(v) => onUpdateLayer(selectedLayer.id, { eventBattle: v })} />
                    </SettingsGroup>
                    <SettingsGroup
                      title="Animasi & Durasi"
                      description="Atur transisi dan pesan alert."
                    >
                      <SelectRow label="Animasi masuk" value={selectedLayer.entranceAnimation} options={['Fade', 'Slide', 'Scale', 'Bounce']} onChange={(v) => onUpdateLayer(selectedLayer.id, { entranceAnimation: v })} />
                      <SelectRow label="Animasi keluar" value={selectedLayer.exitAnimation} options={['Fade', 'Slide', 'Scale']} onChange={(v) => onUpdateLayer(selectedLayer.id, { exitAnimation: v })} />
                      <SliderControl label="Durasi tampil" value={selectedLayer.durationSeconds} min={1} max={30} step={1} suffix="s" onChange={(v) => onUpdateLayer(selectedLayer.id, { durationSeconds: v })} />
                      <div>
                        <label className="block text-[11px] text-[#929DB0] mb-1">
                          Template pesan alert
                        </label>
                        <textarea
                          rows={2}
                          value={selectedLayer.alertMessageTemplate}
                          onChange={(e) =>
                            onUpdateLayer(selectedLayer.id, {
                              alertMessageTemplate: e.target.value,
                            })
                          }
                          className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white"
                        />
                      </div>
                      <SliderControl label="Minimum gift" value={selectedLayer.minimumGiftValue} min={1} max={10000} step={1} suffix=" coins" onChange={(v) => onUpdateLayer(selectedLayer.id, { minimumGiftValue: v })} />
                      <SwitchRow label="Aktifkan suara alert" checked={selectedLayer.alertSoundEnabled} onChange={(v) => onUpdateLayer(selectedLayer.id, { alertSoundEnabled: v })} />
                      <SliderControl label="Volume alert" value={selectedLayer.alertSoundVolume} min={0} max={100} step={1} suffix="%" onChange={(v) => onUpdateLayer(selectedLayer.id, { alertSoundVolume: v })} />
                    </SettingsGroup>
                  </>
                )}

                {selectedLayer.type === 'Camera' && (
                  <SettingsGroup title="Sumber Kamera" description="Atur bingkai dan target FPS kamera.">
                    <SelectRow label="Kamera" value={selectedLayer.cameraFacing} options={['Front', 'Back']} onChange={(v) => onUpdateLayer(selectedLayer.id, { cameraFacing: v })} />
                    <SelectRow label="Bentuk frame" value={selectedLayer.cameraShape} options={['Rectangle', 'Circle', 'Rounded']} onChange={(v) => onUpdateLayer(selectedLayer.id, { cameraShape: v })} />
                    <SelectRow label="Frame rate target" value={String(selectedLayer.cameraFps)} options={['15', '24', '30', '60']} onChange={(v) => onUpdateLayer(selectedLayer.id, { cameraFps: Number(v) })} />
                    <SwitchRow label="Mirror kamera depan" checked={selectedLayer.cameraMirror} onChange={(v) => onUpdateLayer(selectedLayer.id, { cameraMirror: v })} />
                    <SliderControl label="Ketebalan border" value={selectedLayer.borderWidth} min={0} max={12} step={1} suffix="px" onChange={(v) => onUpdateLayer(selectedLayer.id, { borderWidth: v })} />
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Browser Source' && (
                  <SettingsGroup title="Sumber Web" description="Pengaturan widget web HTTPS.">
                    <SliderControl label="Interval refresh" value={selectedLayer.browserRefreshSeconds} min={0} max={300} step={5} suffix="s" onChange={(v) => onUpdateLayer(selectedLayer.id, { browserRefreshSeconds: v })} />
                    <SwitchRow label="Refresh saat diaktifkan" checked={selectedLayer.browserRefreshOnActivate} onChange={(v) => onUpdateLayer(selectedLayer.id, { browserRefreshOnActivate: v })} />
                    <SwitchRow label="Hentikan saat disembunyikan" checked={selectedLayer.browserStopWhenHidden} onChange={(v) => onUpdateLayer(selectedLayer.id, { browserStopWhenHidden: v })} />
                  </SettingsGroup>
                )}

                {['Screen Capture', 'Game Capture'].includes(selectedLayer.type) && (
                  <SettingsGroup title="Tampilan Capture" description="Mode fit layar capture.">
                    <SelectRow label="Mode tampilan" value={selectedLayer.captureFitMode} options={['Fit', 'Fill']} onChange={(v) => onUpdateLayer(selectedLayer.id, { captureFitMode: v })} />
                    <p className="text-[10px] text-[#929DB0]">
                      Preview ini hanya gambar contoh 2D; capture asli memerlukan izin layar saat LIVE.
                    </p>
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Image / Logo' && (
                  <SettingsGroup title="Gambar / Logo" description="Pilih file gambar lokal.">
                    <SelectRow label="Mode gambar" value={selectedLayer.imageFit} options={['Fit', 'Fill', 'Crop']} onChange={(v) => onUpdateLayer(selectedLayer.id, { imageFit: v })} />
                    <SliderControl label="Sudut membulat" value={selectedLayer.cornerRadius} min={0} max={48} step={1} suffix="px" onChange={(v) => onUpdateLayer(selectedLayer.id, { cornerRadius: v })} />
                    <SliderControl label="Ketebalan border" value={selectedLayer.borderWidth} min={0} max={12} step={1} suffix="px" onChange={(v) => onUpdateLayer(selectedLayer.id, { borderWidth: v })} />
                    <ColorPalette title="Warna border" selected={selectedLayer.borderColor} onSelect={(hex) => onUpdateLayer(selectedLayer.id, { borderColor: hex })} />
                    <button
                      type="button"
                      onClick={() => imageInputRef.current?.click()}
                      className="w-full flex items-center justify-center gap-2 py-2 px-3 rounded-lg bg-[#E0B15A] text-[#17130D] text-xs font-bold"
                    >
                      <FolderOpen className="w-4 h-4" />
                      <span>
                        {selectedLayer.detail.startsWith('data:')
                          ? 'Ganti gambar'
                          : 'Pilih gambar dari perangkat'}
                      </span>
                    </button>
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Music Widget' && (
                  <SettingsGroup title="Now Playing" description="Atur gaya widget pemutar musik.">
                    <SwitchRow label="Tampilkan cover" checked={selectedLayer.musicShowCover} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowCover: v })} />
                    <SwitchRow label="Tampilkan judul" checked={selectedLayer.musicShowTitle} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowTitle: v })} />
                    <SwitchRow label="Tampilkan artis" checked={selectedLayer.musicShowArtist} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowArtist: v })} />
                    <SwitchRow label="Tampilkan peminta" checked={selectedLayer.musicShowRequester} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowRequester: v })} />
                    <SelectRow label="Desain player" value={selectedLayer.musicStyle} options={['Spotify', 'Minimal', 'Neon', 'Compact']} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicStyle: v })} />
                    <ColorPalette title="Warna aksen player" selected={selectedLayer.musicAccentColor} onSelect={(hex) => onUpdateLayer(selectedLayer.id, { musicAccentColor: hex })} />
                    <SwitchRow label="Tampilkan progres" checked={selectedLayer.musicShowProgress} onChange={(v) => onUpdateLayer(selectedLayer.id, { musicShowProgress: v })} />
                    <SliderControl label="Jumlah antrean" value={selectedLayer.musicQueueCount} min={1} max={10} step={1} suffix=" lagu" onChange={(v) => onUpdateLayer(selectedLayer.id, { musicQueueCount: v })} />
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Background' && (
                  <SettingsGroup title="Background" description="Atur warna solid atau gradasi.">
                    <SelectRow label="Gaya latar" value={selectedLayer.imageFit === 'Gradient' ? 'Gradient' : 'Solid'} options={['Solid', 'Gradient']} onChange={(v) => onUpdateLayer(selectedLayer.id, { imageFit: v })} />
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">Warna latar (HEX)</label>
                      <input type="text" value={selectedLayer.backgroundColor} onChange={(e) => onUpdateLayer(selectedLayer.id, { backgroundColor: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono" />
                    </div>
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">Warna gradasi akhir (HEX)</label>
                      <input type="text" value={selectedLayer.gradientEndColor} onChange={(e) => onUpdateLayer(selectedLayer.id, { gradientEndColor: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono" />
                    </div>
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Goal Bar' && (
                  <SettingsGroup title="Goal Bar" description="Target follower, gift, atau donasi.">
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">Judul goal</label>
                      <input type="text" value={selectedLayer.goalLabel} onChange={(e) => onUpdateLayer(selectedLayer.id, { goalLabel: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white" />
                    </div>
                    <div className="grid grid-cols-2 gap-2">
                      <div>
                        <label className="block text-[11px] text-[#929DB0] mb-1">Saat ini</label>
                        <input type="number" min={0} value={selectedLayer.goalCurrent} onChange={(e) => onUpdateLayer(selectedLayer.id, { goalCurrent: Math.max(0, Number(e.target.value) || 0) })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white tabular-nums" />
                      </div>
                      <div>
                        <label className="block text-[11px] text-[#929DB0] mb-1">Target</label>
                        <input type="number" min={1} value={selectedLayer.goalTarget} onChange={(e) => onUpdateLayer(selectedLayer.id, { goalTarget: Math.max(1, Number(e.target.value) || 1) })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white tabular-nums" />
                      </div>
                    </div>
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">Satuan</label>
                      <input type="text" value={selectedLayer.goalUnit} onChange={(e) => onUpdateLayer(selectedLayer.id, { goalUnit: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white" />
                    </div>
                    <ColorPalette title="Warna bar" selected={selectedLayer.goalColor} onSelect={(hex) => onUpdateLayer(selectedLayer.id, { goalColor: hex })} />
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Stream Timer' && (
                  <SettingsGroup title="Stream Timer / Jam" description="Uptime LIVE, countdown, atau jam lokal.">
                    <SelectRow label="Mode" value={selectedLayer.timerMode} options={['uptime', 'countdown', 'clock']} onChange={(v) => onUpdateLayer(selectedLayer.id, { timerMode: v as 'uptime' | 'countdown' | 'clock' })} />
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">Label awalan</label>
                      <input type="text" value={selectedLayer.timerPrefix} onChange={(e) => onUpdateLayer(selectedLayer.id, { timerPrefix: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white" />
                    </div>
                    {selectedLayer.timerMode === 'countdown' && (
                      <SliderControl label="Durasi awal" value={Math.round(selectedLayer.timerDurationSeconds / 60)} min={1} max={240} step={1} suffix="m" onChange={(v) => onUpdateLayer(selectedLayer.id, { timerDurationSeconds: v * 60 })} />
                    )}
                    <ColorPalette title="Warna angka" selected={selectedLayer.textColor} onSelect={(hex) => onUpdateLayer(selectedLayer.id, { textColor: hex })} />
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Live Chat' && (
                  <SettingsGroup title="Live Chat Box" description="Menampilkan komentar uji dan event LIVE.">
                    <SliderControl label="Maks pesan" value={selectedLayer.chatMaxMessages} min={2} max={12} step={1} suffix="" onChange={(v) => onUpdateLayer(selectedLayer.id, { chatMaxMessages: v })} />
                    <SliderControl label="Opasitas latar" value={selectedLayer.chatBgOpacity} min={0.15} max={1} step={0.05} suffix="%" asPercent onChange={(v) => onUpdateLayer(selectedLayer.id, { chatBgOpacity: v })} />
                    <SwitchRow label="Tampilkan badge jenis event" checked={selectedLayer.chatShowBadges} onChange={(v) => onUpdateLayer(selectedLayer.id, { chatShowBadges: v })} />
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Social Badge' && (
                  <SettingsGroup title="Social / Sponsor Badge" description="Kartu akun sosial media di layar LIVE.">
                    <SelectRow label="Platform" value={selectedLayer.socialPlatform} options={['TikTok', 'Instagram', 'YouTube', 'Discord', 'Saweria']} onChange={(v) => onUpdateLayer(selectedLayer.id, { socialPlatform: v as Layer['socialPlatform'] })} />
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">Username / Handle</label>
                      <input type="text" value={selectedLayer.socialHandle} onChange={(e) => onUpdateLayer(selectedLayer.id, { socialHandle: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white" />
                    </div>
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">Subtitle</label>
                      <input type="text" value={selectedLayer.socialSubtitle} onChange={(e) => onUpdateLayer(selectedLayer.id, { socialSubtitle: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white" />
                    </div>
                    <ColorPalette title="Warna aksen" selected={selectedLayer.socialAccentColor} onSelect={(hex) => onUpdateLayer(selectedLayer.id, { socialAccentColor: hex })} />
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'QR Code' && (
                  <SettingsGroup title="QR Code Overlay" description="QRIS donasi, Saweria, atau tautan sosial.">
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">Label QR</label>
                      <input type="text" value={selectedLayer.qrLabel} onChange={(e) => onUpdateLayer(selectedLayer.id, { qrLabel: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white" />
                    </div>
                    <div>
                      <label className="block text-[11px] text-[#929DB0] mb-1">URL / Payload QR</label>
                      <textarea rows={2} value={selectedLayer.qrPayload} onChange={(e) => onUpdateLayer(selectedLayer.id, { qrPayload: e.target.value })} className="w-full px-3 py-1.5 rounded-lg bg-[#0B0F16] border border-[#30394A] text-xs text-white font-mono" />
                    </div>
                    <button
                      type="button"
                      onClick={() => onUpdateLayer(selectedLayer.id, { qrPayload: GEOZEN_QRIS_PAYLOAD, qrLabel: 'Support / QRIS' })}
                      className="w-full py-1.5 px-3 rounded-lg border border-[#30394A] text-[11px] font-semibold text-[#E0B15A] hover:border-[#E0B15A]"
                    >
                      Gunakan QRIS GEOZEN
                    </button>
                    <ColorPalette title="Warna QR" selected={selectedLayer.qrFgColor} onSelect={(hex) => onUpdateLayer(selectedLayer.id, { qrFgColor: hex })} />
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Frame Border' && (
                  <SettingsGroup title="Frame Border" description="Bingkai sudut neon/emas untuk layar LIVE.">
                    <SelectRow label="Gaya frame" value={selectedLayer.frameStyle} options={['Neon Gold', 'Cyber Blue', 'Gradient Corner', 'Minimal']} onChange={(v) => onUpdateLayer(selectedLayer.id, { frameStyle: v as Layer['frameStyle'] })} />
                    <SliderControl label="Ketebalan garis" value={selectedLayer.frameThickness} min={2} max={12} step={1} suffix="px" onChange={(v) => onUpdateLayer(selectedLayer.id, { frameThickness: v })} />
                  </SettingsGroup>
                )}

                {selectedLayer.type === 'Audio Visualizer' && (
                  <SettingsGroup title="Audio Visualizer" description="Equalizer reaktif dari mikrofon/musik.">
                    <SelectRow label="Gaya bar" value={selectedLayer.visualizerStyle} options={['Bars', 'Mirror', 'Pulse']} onChange={(v) => onUpdateLayer(selectedLayer.id, { visualizerStyle: v as Layer['visualizerStyle'] })} />
                    <SliderControl label="Jumlah bar" value={selectedLayer.visualizerBars} min={6} max={28} step={2} suffix="" onChange={(v) => onUpdateLayer(selectedLayer.id, { visualizerBars: v })} />
                    <ColorPalette title="Warna visualizer" selected={selectedLayer.visualizerColor} onSelect={(hex) => onUpdateLayer(selectedLayer.id, { visualizerColor: hex })} />
                  </SettingsGroup>
                )}

                <div className="pt-2 border-t border-[#30394A] space-y-2">
                  <SwitchRow label="Lock layer" checked={selectedLayer.locked} onChange={(v) => { checkpoint(); onUpdateLayer(selectedLayer.id, { locked: v }); }} />
                  <SwitchRow label="Visible" checked={selectedLayer.visible} onChange={(v) => { checkpoint(); onUpdateLayer(selectedLayer.id, { visible: v }); }} />
                </div>
              </div>
            )}
          </aside>
        )}
      </div>

      {/* Bottom Dock */}
      <div className="flex items-center justify-around gap-2 px-4 py-2 bg-[#171E2A] border-t border-white/10 shrink-0">
        {(['Canvas', 'Layers', 'Settings'] as const).map((tabName) => (
          <button
            key={tabName}
            type="button"
            onClick={() => setEditorTab(tabName)}
            className={`px-4 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
              editorTab === tabName
                ? 'bg-[#30291D] text-[#E0B15A] border border-[#E0B15A]/40'
                : 'text-[#929DB0] hover:text-white'
            }`}
          >
            {tabName}
          </button>
        ))}
        <button
          type="button"
          onClick={() => {
            checkpoint();
            setShowAddDialog(true);
          }}
          aria-label="Add overlay element"
          className="p-2 rounded-lg bg-[#E0B15A] text-[#17130D] hover:bg-[#F3D18A]"
        >
          <Plus className="w-4 h-4" />
        </button>
      </div>

      {renderDialogs()}
    </div>
  );
}

function SourceIcon({ type, className }: { type: string; className?: string }) {
  switch (type) {
    case 'Screen Capture':
    case 'Game Capture':
      return <Smartphone className={className} />;
    case 'Browser Source':
      return <Globe className={className} />;
    case 'Camera':
      return <Video className={className} />;
    case 'Image / Logo':
      return <ImageIcon className={className} />;
    case 'Text':
    case 'Running Text':
      return <Type className={className} />;
    case 'LIVE Alert':
      return <Bell className={className} />;
    case 'Music Widget':
      return <Music className={className} />;
    case 'Goal Bar':
      return <Trophy className={className} />;
    case 'Stream Timer':
      return <Clock className={className} />;
    case 'Live Chat':
      return <MessageCircle className={className} />;
    case 'Social Badge':
      return <Share2 className={className} />;
    case 'QR Code':
      return <QrCode className={className} />;
    case 'Frame Border':
      return <Frame className={className} />;
    case 'Audio Visualizer':
      return <Activity className={className} />;
    default:
      return <Layers className={className} />;
  }
}

function SettingsGroup({
  title,
  description,
  children,
}: {
  title: string;
  description: string;
  children: React.ReactNode;
}) {
  const [open, setOpen] = useState(true);
  return (
    <div className="bg-[#202938] rounded-xl p-3 space-y-2">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="w-full flex items-center justify-between gap-2 text-left"
      >
        <div>
          <p className="text-xs font-semibold text-white">{title}</p>
          <p className="text-[10px] text-[#929DB0]">{description}</p>
        </div>
        {open ? (
          <ChevronUp className="w-4 h-4 text-[#E0B15A] shrink-0" />
        ) : (
          <ChevronDown className="w-4 h-4 text-[#E0B15A] shrink-0" />
        )}
      </button>
      {open && <div className="space-y-2 pt-1">{children}</div>}
    </div>
  );
}

function SliderControl({
  label,
  value,
  min,
  max,
  step,
  suffix,
  asPercent = false,
  onChange,
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  step: number;
  suffix: string;
  asPercent?: boolean;
  onChange: (value: number) => void;
}) {
  const shown = asPercent ? Math.round(value * 100) : Math.round(value * 100) / 100;
  return (
    <div className="space-y-0.5">
      <div className="flex items-center justify-between text-[11px]">
        <span className="text-white">{label}</span>
        <span className="text-[#E0B15A] tabular-nums">
          {shown}
          {suffix}
        </span>
      </div>
      <input
        type="range"
        min={min}
        max={max}
        step={step}
        value={Math.max(min, Math.min(max, value))}
        onChange={(e) => onChange(Number(e.target.value))}
        className="w-full"
      />
    </div>
  );
}

function SelectRow({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: string;
  options: string[];
  onChange: (v: string) => void;
}) {
  return (
    <div className="flex items-center justify-between gap-2 text-[11px]">
      <span className="text-white">{label}</span>
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="px-2.5 py-1 rounded-lg bg-[#0B0F16] border border-[#30394A] text-[11px] text-white"
      >
        {options.map((o) => (
          <option key={o} value={o}>
            {o}
          </option>
        ))}
      </select>
    </div>
  );
}

function SwitchRow({
  label,
  checked,
  onChange,
}: {
  label: string;
  checked: boolean;
  onChange: (v: boolean) => void;
}) {
  return (
    <div className="flex items-center justify-between gap-2 text-[11px]">
      <span className="text-white">{label}</span>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        onClick={() => onChange(!checked)}
        className={`relative inline-flex h-5 w-9 shrink-0 items-center rounded-full transition-colors ${
          checked ? 'bg-[#E0B15A]' : 'bg-[#30394A]'
        }`}
      >
        <span
          className={`inline-block h-3.5 w-3.5 transform rounded-full bg-white transition-transform ${
            checked ? 'translate-x-4.5' : 'translate-x-1'
          }`}
        />
      </button>
    </div>
  );
}

function ColorPalette({
  title,
  selected,
  onSelect,
}: {
  title: string;
  selected: string;
  onSelect: (hex: string) => void;
}) {
  return (
    <div className="space-y-1.5">
      <p className="text-[11px] text-white">{title}</p>
      <div className="flex flex-wrap gap-1.5">
        {COLOR_PALETTE.map((hex) => (
          <button
            key={hex}
            type="button"
            aria-label={hex}
            onClick={() => onSelect(hex)}
            className="w-6 h-6 rounded-full border-2 transition-transform hover:scale-110"
            style={{
              backgroundColor: hex,
              borderColor:
                selected.toLowerCase() === hex.toLowerCase()
                  ? '#E0B15A'
                  : 'rgba(255,255,255,0.3)',
            }}
          />
        ))}
      </div>
    </div>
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
      className="fixed inset-0 z-50 bg-black/70 flex items-center justify-center p-4"
      onClick={onClose}
    >
      <div
        className="bg-[#171E2A] border border-white/10 rounded-2xl p-5 w-full max-w-md space-y-4 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between gap-2">
          <h3 className="text-sm font-bold text-white truncate">{title}</h3>
          <button
            type="button"
            onClick={onClose}
            className="p-1 text-[#929DB0] hover:text-white"
            aria-label="Close modal"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}

function MenuAction({
  children,
  onClick,
  danger = false,
  disabled = false,
}: {
  children: React.ReactNode;
  onClick: () => void;
  danger?: boolean;
  disabled?: boolean;
}) {
  return (
    <button
      type="button"
      disabled={disabled}
      onClick={onClick}
      className={`w-full text-left px-3 py-2.5 rounded-lg text-sm font-medium transition-colors disabled:opacity-40 ${
        danger ? 'text-[#FF8585] hover:bg-[#FF8585]/10' : 'text-white hover:bg-[#202938]'
      }`}
    >
      {children}
    </button>
  );
}
