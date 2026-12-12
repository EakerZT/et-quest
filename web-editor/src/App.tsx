import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  applyNodeChanges,
  Background,
  ConnectionLineType,
  Controls,
  MiniMap,
  ReactFlow,
  type Connection,
  type Edge,
  type Node,
  type NodeChange,
  type EdgeChange,
} from '@xyflow/react';
import {
  CheckCircle2,
  FolderKanban,
  FolderPlus,
  GitBranch,
  Globe,
  Languages,
  LayoutGrid,
  Pencil,
  Plus,
  RefreshCw,
  Save,
  Settings2,
  Undo2,
  Redo2,
} from 'lucide-react';
import { api } from './api';
import { getInitialUiLang, t, type UiLang } from './i18n';
import type { AllQuestOption, Chapter, ChapterGroup, PackSummary, Quest, QuestDependency } from './types';
import { QuestNode } from './components/QuestNode';
import { StraightCenterEdge } from './components/StraightCenterEdge';
import { InspectorPanel } from './components/InspectorPanel';
import { LangModal } from './components/LangModal';
import { NewQuestModal } from './components/NewQuestModal';
import { ChapterGroupsModal, type ChapterOrderUpdate } from './components/ChapterGroupsModal';
import { ChapterEditModal } from './components/ChapterEditModal';
import { NewChapterModal } from './components/NewChapterModal';

const WORLD_SCALE = 56;
const nodeTypes = { quest: QuestNode };
const edgeTypes = { straightCenter: StraightCenterEdge };
const NODE_ORIGIN: [number, number] = [0.5, 0.5];

function snapGrid(v: number): number {
  return Number.isFinite(v) ? Math.round(v * 2) / 2 : 0;
}

function normalizeDependencies(deps?: unknown[]): QuestDependency[] {
  if (!Array.isArray(deps)) return [];
  const out: QuestDependency[] = [];
  for (const raw of deps) {
    if (typeof raw === 'string' && raw) {
      out.push({ id: raw, hide_line: false });
    } else if (raw && typeof raw === 'object' && 'id' in raw && typeof (raw as QuestDependency).id === 'string') {
      const obj = raw as QuestDependency;
      out.push({ id: obj.id, hide_line: !!obj.hide_line });
    }
  }
  return out;
}

function normalizeChapter(ch: Chapter): Chapter {
  return {
    ...ch,
    quests: (ch.quests ?? []).map((q) => ({
      ...q,
      x: typeof q.x === 'number' && Number.isFinite(q.x) ? q.x : 0,
      y: typeof q.y === 'number' && Number.isFinite(q.y) ? q.y : 0,
      dependencies: normalizeDependencies(q.dependencies as unknown[]),
      task_groups: (q.task_groups ?? []).map((g) =>
        g.type === 'et_quest:item'
          ? {
              ...g,
              entries: (g.entries ?? []).map((e) => ({
                ...e,
                kind: e.kind ?? (e.fluid || e.fluid_tag ? 'fluid' : 'item'),
              })),
            }
          : g
      ),
      rewards: q.rewards ?? [],
    })),
  };
}

export function App() {
  const [uiLang, setUiLang] = useState<UiLang>(getInitialUiLang);
  const [packLocale, setPackLocale] = useState<'zh_cn' | 'en_us'>('zh_cn');
  const [zhCn, setZhCn] = useState<Record<string, string>>({});
  const [enUs, setEnUs] = useState<Record<string, string>>({});
  const [langModalOpen, setLangModalOpen] = useState(false);
  const [newQuestModalOpen, setNewQuestModalOpen] = useState(false);
  const [newChapterModalOpen, setNewChapterModalOpen] = useState(false);
  const [newChapterInitialGroup, setNewChapterInitialGroup] = useState<string | undefined>(undefined);
  const [groupsModalOpen, setGroupsModalOpen] = useState(false);
  const [editingChapter, setEditingChapter] = useState<Chapter | null>(null);

  const [pack, setPack] = useState<PackSummary | null>(null);
  const [allQuests, setAllQuests] = useState<AllQuestOption[]>([]);
  const [chapter, setChapter] = useState<Chapter | null>(null);
  const [rfNodes, setRfNodes] = useState<Node[]>([]);
  const [selectedQuestId, setSelectedQuestId] = useState<string | null>(null);
  const [inspectorOpen, setInspectorOpen] = useState(false);
  const [dirty, setDirty] = useState(false);
  const [status, setStatus] = useState<{ kind: 'ok' | 'error' | 'info'; text: string } | null>(null);
  const shiftHeldRef = useRef(false);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Shift') shiftHeldRef.current = true;
    };
    const onKeyUp = (e: KeyboardEvent) => {
      if (e.key === 'Shift') shiftHeldRef.current = false;
    };
    const onBlur = () => {
      shiftHeldRef.current = false;
    };
    window.addEventListener('keydown', onKeyDown);
    window.addEventListener('keyup', onKeyUp);
    window.addEventListener('blur', onBlur);
    return () => {
      window.removeEventListener('keydown', onKeyDown);
      window.removeEventListener('keyup', onKeyUp);
      window.removeEventListener('blur', onBlur);
    };
  }, []);

  const [past, setPast] = useState<Chapter[]>([]);
  const [future, setFuture] = useState<Chapter[]>([]);

  const resolveText = useCallback(
    (raw?: string): string => {
      if (!raw) return '';
      if (raw.startsWith('@')) {
        const key = raw.slice(1);
        const primary = packLocale === 'zh_cn' ? zhCn : enUs;
        const fallback = packLocale === 'zh_cn' ? enUs : zhCn;
        return primary[key] || fallback[key] || raw;
      }
      return raw;
    },
    [packLocale, zhCn, enUs]
  );

  const toggleUiLang = () => {
    const next: UiLang = uiLang === 'zh' ? 'en' : 'zh';
    setUiLang(next);
    localStorage.setItem('et_quest_ui_lang', next);
  };

  const loadLangFiles = useCallback(async () => {
    try {
      const bundle = await api.getLang();
      setZhCn(bundle.entries.zh_cn ?? {});
      setEnUs(bundle.entries.en_us ?? {});
    } catch {
      // ignore if lang files not initialized yet
    }
  }, []);

  const loadPackAndChapter = useCallback(
    async (preferredChapterId?: string) => {
      try {
        const [p, qRes] = await Promise.all([
          api.getPack(),
          api.getAllQuests().catch(() => ({ quests: [] as AllQuestOption[] })),
          loadLangFiles(),
        ]);
        setPack(p);
        setAllQuests(qRes.quests ?? []);
        const targetId = preferredChapterId ?? p.chapters[0]?.id;
        if (targetId) {
          const ch = normalizeChapter(await api.getChapter(targetId));
          setChapter(ch);
          setSelectedQuestId(null);
          setInspectorOpen(false);
          setPast([]);
          setFuture([]);
          setDirty(false);
        } else {
          setChapter(null);
        }
      } catch (err) {
        setStatus({ kind: 'error', text: (err as Error).message });
      }
    },
    [loadLangFiles]
  );

  useEffect(() => {
    loadPackAndChapter();
  }, [loadPackAndChapter]);

  const mutateChapter = useCallback((updater: (prev: Chapter) => Chapter) => {
    setChapter((prev) => {
      if (!prev) return prev;
      const next = updater(prev);
      setPast((h) => [...h.slice(-30), prev]);
      setFuture([]);
      setDirty(true);
      return next;
    });
  }, []);

  const handleResizeQuest = useCallback(
    (questId: string, nextSize: number) => {
      const clamped = Math.max(0.5, Math.min(3.0, Math.round(nextSize * 10) / 10));
      mutateChapter((prev) => ({
        ...prev,
        quests: prev.quests.map((q) => (q.id === questId ? { ...q, size: clamped } : q)),
      }));
    },
    [mutateChapter]
  );

  // Synchronize React Flow controlled nodes ONLY when chapter data or lang changes (never on selection!)
  useEffect(() => {
    if (!chapter) {
      setRfNodes([]);
      return;
    }
    setRfNodes((prevNodes) => {
      const prevSelected = new Set(prevNodes.filter((n) => n.selected).map((n) => n.id));
      const chapterDefaultShape =
        chapter.default_quest_shape ||
        (typeof pack?.config?.default_quest_shape === 'string' ? pack.config.default_quest_shape : 'square');
      return chapter.quests.map((q) => ({
        id: q.id,
        type: 'quest',
        position: {
          x: (Number.isFinite(q.x) ? q.x : 0) * WORLD_SCALE,
          y: (Number.isFinite(q.y) ? q.y : 0) * WORLD_SCALE,
        },
        selected: prevSelected.has(q.id),
        draggable: true,
        data: {
          quest: q,
          resolvedTitle: resolveText(q.title) || q.id,
          defaultShape: chapterDefaultShape,
          onResizeQuest: handleResizeQuest,
        },
      }));
    });
  }, [chapter, pack, resolveText, handleResizeQuest]);

  const undo = () => {
    if (!chapter || past.length === 0) return;
    const prev = past[past.length - 1];
    setPast((h) => h.slice(0, -1));
    setFuture((f) => [chapter, ...f]);
    setChapter(prev);
    setDirty(true);
  };

  const redo = () => {
    if (!chapter || future.length === 0) return;
    const next = future[0];
    setFuture((f) => f.slice(1));
    setPast((h) => [...h, chapter]);
    setChapter(next);
    setDirty(true);
  };

  const mergedAllQuests: AllQuestOption[] = useMemo(() => {
    const others = chapter ? allQuests.filter((q) => q.chapter_id !== chapter.id) : allQuests;
    if (!chapter) return others;
    const current: AllQuestOption[] = chapter.quests.map((q) => ({
      id: q.id,
      chapter_id: chapter.id,
      chapter_title: chapter.title || chapter.id,
      title: q.title || q.id,
      icon: q.icon,
    }));
    return [...current, ...others];
  }, [allQuests, chapter]);

  const edges: Edge[] = useMemo(() => {
    if (!chapter) return [];
    const inChapter = new Set(chapter.quests.map((q) => q.id));
    const list: Edge[] = [];
    for (const q of chapter.quests) {
      for (const dep of q.dependencies ?? []) {
        if (inChapter.has(dep.id)) {
          const hidden = !!dep.hide_line;
          list.push({
            id: `${dep.id}->${q.id}`,
            source: dep.id,
            target: q.id,
            type: 'straightCenter',
            data: { hidden },
          });
        }
      }
    }
    return list;
  }, [chapter]);

  // Smooth live dragging via applyNodeChanges
  const onNodesChange = useCallback((changes: NodeChange[]) => {
    setRfNodes((nds) => applyNodeChanges(changes, nds));
    for (const ch of changes) {
      if (ch.type === 'select' && ch.selected) {
        setSelectedQuestId(ch.id);
      }
    }
  }, []);

  // Commit snapped world coordinates into chapter state on drag end
  const onNodeDragStop = useCallback(
    (_event: unknown, node: Node) => {
      const nx = snapGrid(node.position.x / WORLD_SCALE);
      const ny = snapGrid(node.position.y / WORLD_SCALE);
      mutateChapter((prev) => ({
        ...prev,
        quests: prev.quests.map((q) => (q.id === node.id ? { ...q, x: nx, y: ny } : q)),
      }));
    },
    [mutateChapter]
  );

  const onEdgesChange = useCallback(
    (changes: EdgeChange[]) => {
      const removed = changes.filter((c) => c.type === 'remove');
      if (removed.length === 0) return;
      mutateChapter((prev) => {
        const removeSet = new Set(removed.map((r) => r.id));
        return {
          ...prev,
          quests: prev.quests.map((q) => ({
            ...q,
            dependencies: (q.dependencies ?? []).filter((dep) => !removeSet.has(`${dep.id}->${q.id}`)),
          })),
        };
      });
    },
    [mutateChapter]
  );

  const onConnect = useCallback(
    (conn: Connection) => {
      if (!conn.source || !conn.target || conn.source === conn.target) return;
      const hideLine = shiftHeldRef.current;
      mutateChapter((prev) => ({
        ...prev,
        quests: prev.quests.map((q) => {
          if (q.id !== conn.target) return q;
          const existing = q.dependencies ?? [];
          const idx = existing.findIndex((d) => d.id === conn.source);
          if (idx >= 0) {
            const copy = [...existing];
            copy[idx] = { id: conn.source!, hide_line: hideLine };
            return { ...q, dependencies: copy };
          }
          return { ...q, dependencies: [...existing, { id: conn.source!, hide_line: hideLine }] };
        }),
      }));
    },
    [mutateChapter]
  );

  const handleCreateQuest = (
    fullId: string,
    localeTitle: string,
    iconItem: string,
    shape: string,
    iconComponents?: Record<string, unknown>
  ) => {
    if (!chapter) return;
    const dotPrefix = `et_quest.${fullId.replace(/\//g, '.')}`;
    const idx = chapter.quests.length;
    const newQuest: Quest = {
      id: fullId,
      x: snapGrid((idx % 5) * 2.5),
      y: snapGrid(Math.floor(idx / 5) * 2.0),
      shape: shape || undefined,
      icon: iconItem
        ? {
            item: iconItem,
            components: iconComponents && Object.keys(iconComponents).length > 0 ? iconComponents : undefined,
          }
        : undefined,
      title: `@${dotPrefix}.title`,
      dependencies: selectedQuestId ? [{ id: selectedQuestId, hide_line: false }] : [],
      task_groups: [],
      rewards: [],
    };
    if (packLocale === 'zh_cn') {
      setZhCn((prev) => ({
        ...prev,
        [`${dotPrefix}.title`]: localeTitle,
      }));
    } else {
      setEnUs((prev) => ({
        ...prev,
        [`${dotPrefix}.title`]: localeTitle,
      }));
    }
    mutateChapter((prev) => ({ ...prev, quests: [...prev.quests, newQuest] }));
    setSelectedQuestId(fullId);
  };

  const handleRenameQuestId = (oldId: string, newId: string) => {
    if (!chapter || oldId === newId) return;
    if (chapter.quests.some((q) => q.id === newId)) {
      setStatus({
        kind: 'error',
        text: uiLang === 'zh' ? `任务 ID "${newId}" 已存在` : `Quest ID "${newId}" already exists`,
      });
      return;
    }
    const oldPrefix = `et_quest.${oldId.replace(/\//g, '.')}.`;
    const newPrefix = `et_quest.${newId.replace(/\//g, '.')}.`;

    const rewriteRef = (s?: string): string | undefined => {
      if (!s) return s;
      if (s.startsWith(`@${oldPrefix}`)) {
        return `@${newPrefix}${s.slice(oldPrefix.length + 1)}`;
      }
      return s;
    };

    const migrateMap = (map: Record<string, string>) => {
      const next: Record<string, string> = {};
      for (const [k, v] of Object.entries(map)) {
        if (k.startsWith(oldPrefix)) {
          next[newPrefix + k.slice(oldPrefix.length)] = v;
        } else {
          next[k] = v;
        }
      }
      return next;
    };

    setZhCn(migrateMap);
    setEnUs(migrateMap);

    mutateChapter((prev) => ({
      ...prev,
      quests: prev.quests.map((q) => {
        if (q.id === oldId) {
          return {
            ...q,
            id: newId,
            title: rewriteRef(q.title),
            description: (q.description ?? []).map((line) => rewriteRef(line) ?? line),
          };
        }
        if (q.dependencies?.some((d) => d.id === oldId)) {
          return {
            ...q,
            dependencies: q.dependencies.map((d) => (d.id === oldId ? { ...d, id: newId } : d)),
          };
        }
        return q;
      }),
    }));
    setSelectedQuestId(newId);
    setStatus({
      kind: 'ok',
      text:
        uiLang === 'zh'
          ? `已重命名 ${oldId} → ${newId}（依赖与翻译键已同步更新）`
          : `Renamed ${oldId} → ${newId} (dependencies & lang keys updated)`,
    });
  };

  const handleCreateChapter = async (
    id: string,
    displayTitle: string,
    groupId: string,
    iconItem: string,
    defaultShape: string,
    iconComponents?: Record<string, unknown>
  ) => {
    const key = `et_quest.chapter.${id}.title`;
    const nextZh = packLocale === 'zh_cn' ? { ...zhCn, [key]: displayTitle } : zhCn;
    const nextEn = packLocale === 'en_us' ? { ...enUs, [key]: displayTitle } : enUs;
    const fresh: Chapter = {
      id,
      group: groupId,
      order_index: pack?.chapters.length ?? 0,
      title: `@${key}`,
      icon: iconItem
        ? {
            item: iconItem,
            components: iconComponents && Object.keys(iconComponents).length > 0 ? iconComponents : undefined,
          }
        : undefined,
      default_quest_shape: defaultShape || undefined,
      quests: [],
    };
    await api.putLang(packLocale, packLocale === 'zh_cn' ? nextZh : nextEn);
    await api.putChapter(fresh);
    setZhCn(nextZh);
    setEnUs(nextEn);
    setStatus({ kind: 'ok', text: `${t(uiLang, 'createdChapter')}: ${id}` });
    await loadPackAndChapter(id);
  };

  const openChapterEditor = async (chapterId: string) => {
    try {
      const target = chapter?.id === chapterId ? chapter : normalizeChapter(await api.getChapter(chapterId));
      setEditingChapter(target);
    } catch (err) {
      setStatus({ kind: 'error', text: (err as Error).message });
    }
  };

  const handleSaveChapterModal = async (
    updated: Chapter,
    nextZh: Record<string, string>,
    nextEn: Record<string, string>
  ) => {
    await Promise.all([api.putLang('zh_cn', nextZh), api.putLang('en_us', nextEn)]);
    await api.putChapter(updated);
    setZhCn(nextZh);
    setEnUs(nextEn);
    if (chapter?.id === updated.id) {
      setChapter(updated);
      setDirty(false);
    }
    const updatedPack = await api.getPack();
    setPack(updatedPack);
    setStatus({
      kind: 'ok',
      text: uiLang === 'zh' ? `已保存章节 "${updated.id}" 并热重载` : `Saved chapter "${updated.id}" & reloaded`,
    });
  };

  const handleDeleteChapterModal = async (chapterId: string) => {
    await api.deleteChapter(chapterId);
    setStatus({
      kind: 'ok',
      text: uiLang === 'zh' ? `已删除章节 "${chapterId}"` : `Deleted chapter "${chapterId}"`,
    });
    await loadPackAndChapter();
  };

  const openNewChapterModal = (groupId?: string) => {
    setNewChapterInitialGroup(groupId);
    setNewChapterModalOpen(true);
  };

  const openNewQuestForChapter = async (chapterId: string) => {
    if (chapter?.id !== chapterId) {
      await loadPackAndChapter(chapterId);
    }
    setNewQuestModalOpen(true);
  };

  const handleSaveGroupsModal = async (
    nextGroups: ChapterGroup[],
    nextZh: Record<string, string>,
    nextEn: Record<string, string>,
    chapterUpdates: ChapterOrderUpdate[]
  ) => {
    await Promise.all([api.putLang('zh_cn', nextZh), api.putLang('en_us', nextEn)]);
    await api.putPack({ chapter_groups: nextGroups });
    for (const upd of chapterUpdates) {
      const fullCh =
        chapter?.id === upd.id ? chapter : normalizeChapter(await api.getChapter(upd.id));
      const patched: Chapter = { ...fullCh, group: upd.group, order_index: upd.order_index };
      await api.putChapter(patched);
      if (chapter?.id === upd.id) {
        setChapter(patched);
      }
    }
    setZhCn(nextZh);
    setEnUs(nextEn);
    const updatedPack = await api.getPack();
    setPack(updatedPack);
    setStatus({
      kind: 'ok',
      text: uiLang === 'zh' ? '章节组与章节顺序已保存并热重载' : 'Saved chapter groups & ordering',
    });
  };

  const saveChapter = useCallback(async () => {
    if (!chapter) return;
    try {
      const res = await api.putChapter(chapter);
      await Promise.all([api.putLang('zh_cn', zhCn), api.putLang('en_us', enUs)]);
      setDirty(false);
      setStatus({
        kind: res.ok ? 'ok' : 'error',
        text: res.ok
          ? `${t(uiLang, 'savedReload')} (${res.pack_hash.slice(0, 8)})`
          : `${t(uiLang, 'validationFailed')}: ${res.issues.map((i) => i.message).join('; ')}`,
      });
      const updatedPack = await api.getPack();
      setPack(updatedPack);
    } catch (err) {
      setStatus({ kind: 'error', text: (err as Error).message });
    }
  }, [chapter, zhCn, enUs, uiLang]);

  // Intercept Ctrl+S / Cmd+S to save & hot-reload instead of browser Save Page dialog
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
        e.preventDefault();
        saveChapter();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [saveChapter]);

  const handleSaveLangModal = async (nextZh: Record<string, string>, nextEn: Record<string, string>) => {
    await Promise.all([api.putLang('zh_cn', nextZh), api.putLang('en_us', nextEn)]);
    setZhCn(nextZh);
    setEnUs(nextEn);
    setStatus({ kind: 'ok', text: t(uiLang, 'langSaved') });
  };

  const handleActiveLangUpdate = (key: string, value: string) => {
    if (packLocale === 'zh_cn') {
      setZhCn((prev) => ({ ...prev, [key]: value }));
    } else {
      setEnUs((prev) => ({ ...prev, [key]: value }));
    }
    setDirty(true);
  };

  const runAutoLayout = async () => {
    if (!chapter) return;
    try {
      if (dirty) {
        await api.putChapter(chapter);
      }
      const laidOut = normalizeChapter(await api.autoLayout(chapter.id));
      setChapter(laidOut);
      setDirty(false);
      setStatus({ kind: 'ok', text: t(uiLang, 'autoLayoutDone') });
    } catch (err) {
      setStatus({ kind: 'error', text: (err as Error).message });
    }
  };

  const runValidate = async () => {
    try {
      const res = await api.validate();
      setStatus({
        kind: res.ok ? 'ok' : 'error',
        text: res.ok
          ? `${t(uiLang, 'validationPassed')} (${res.issues.length})`
          : `${res.issues.length}: ${res.issues.map((i) => `${i.code}: ${i.message}`).join(' | ')}`,
      });
    } catch (err) {
      setStatus({ kind: 'error', text: (err as Error).message });
    }
  };

  const runReload = async () => {
    try {
      const res = await api.reload();
      setStatus({ kind: 'ok', text: `${t(uiLang, 'reloadedOk')} (${res.pack_hash.slice(0, 8)})` });
      await loadPackAndChapter(chapter?.id);
    } catch (err) {
      setStatus({ kind: 'error', text: (err as Error).message });
    }
  };

  const selectedQuest = useMemo(
    () => chapter?.quests.find((q) => q.id === selectedQuestId) ?? null,
    [chapter, selectedQuestId]
  );

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand">
          <GitBranch size={16} color="#60a5fa" />
          {t(uiLang, 'brand')}
        </div>

        <button className="btn" onClick={() => setGroupsModalOpen(true)}>
          <FolderKanban size={14} /> {uiLang === 'zh' ? '管理章节组' : 'Groups'}
        </button>
        <button className="btn" onClick={() => openNewChapterModal(undefined)}>
          <FolderPlus size={14} /> {t(uiLang, 'newChapter')}
        </button>
        <button className="btn" onClick={runAutoLayout} disabled={!chapter}>
          <LayoutGrid size={14} /> {t(uiLang, 'autoLayout')}
        </button>
        <button className="btn" onClick={undo} disabled={past.length === 0} title={t(uiLang, 'undo')}>
          <Undo2 size={14} />
        </button>
        <button className="btn" onClick={redo} disabled={future.length === 0} title={t(uiLang, 'redo')}>
          <Redo2 size={14} />
        </button>

        <div className="spacer" />

        {/* Pack language preview toggle & Lang modal */}
        <button
          className="btn"
          onClick={() => setPackLocale((l) => (l === 'zh_cn' ? 'en_us' : 'zh_cn'))}
          title={t(uiLang, 'previewLang')}
        >
          <Languages size={14} /> {packLocale === 'zh_cn' ? 'zh_cn' : 'en_us'}
        </button>
        <button className="btn" onClick={() => setLangModalOpen(true)}>
          {t(uiLang, 'langFile')}
        </button>

        {/* UI language toggle */}
        <button className="btn" onClick={toggleUiLang} title="Switch UI Language">
          <Globe size={14} /> {uiLang === 'zh' ? '中文' : 'EN'}
        </button>

        <button className="btn" onClick={runValidate}>
          <CheckCircle2 size={14} /> {t(uiLang, 'validate')}
        </button>
        <button className="btn" onClick={runReload}>
          <RefreshCw size={14} /> {t(uiLang, 'reload')}
        </button>
        <button className="btn btn-primary" onClick={saveChapter} disabled={!chapter}>
          <Save size={14} /> {dirty ? t(uiLang, 'saveDirty') : t(uiLang, 'save')}
        </button>
      </header>

      <div className="workspace">
        <aside className="sidebar-left">
          <div className="section-title">
            <span>{t(uiLang, 'chapters')}</span>
            <button
              className="btn btn-sm"
              style={{ padding: '1px 5px' }}
              onClick={() => openNewChapterModal('')}
              title={uiLang === 'zh' ? '新建顶级章节' : 'New Top-Level Chapter'}
            >
              <Plus size={11} />
            </button>
          </div>

          {/* Unified interleaved sidebar: top-level chapters & chapter groups sorted by order_index */}
          {(() => {
            const groups = pack?.chapter_groups ?? [];
            const chapters = pack?.chapters ?? [];
            const groupIds = new Set(groups.map((g) => g.id));
            type Section =
              | { kind: 'group'; order: number; key: string; group: (typeof groups)[number] }
              | { kind: 'chapter'; order: number; key: string; ch: (typeof chapters)[number] };
            const sections: Section[] = [];
            for (const g of groups) {
              sections.push({ kind: 'group', order: g.order_index ?? 0, key: `g:${g.id}`, group: g });
            }
            for (const ch of chapters) {
              if (!ch.group || !groupIds.has(ch.group)) {
                sections.push({ kind: 'chapter', order: ch.order_index ?? 0, key: `c:${ch.id}`, ch });
              }
            }
            sections.sort((a, b) => a.order - b.order || a.key.localeCompare(b.key));

            const renderChapterRow = (ch: (typeof chapters)[number]) => (
              <div key={ch.id} className={`chapter-row ${chapter?.id === ch.id ? 'active' : ''}`}>
                <button className="chapter-select-btn" onClick={() => loadPackAndChapter(ch.id)}>
                  <span className="chapter-name">{resolveText(ch.title) || ch.id}</span>
                  <span className="pill">{ch.quest_count}</span>
                </button>
                <button
                  className="btn btn-sm chapter-edit-btn"
                  onClick={() => openChapterEditor(ch.id)}
                  title={uiLang === 'zh' ? '编辑章节' : 'Edit Chapter'}
                >
                  <Settings2 size={11} />
                </button>
                <button
                  className="btn btn-sm chapter-edit-btn"
                  onClick={() => openNewQuestForChapter(ch.id)}
                  title={t(uiLang, 'addQuest')}
                >
                  <Plus size={11} />
                </button>
              </div>
            );

            return sections.map((sec) => {
              if (sec.kind === 'chapter') {
                return renderChapterRow(sec.ch);
              }
              const group = sec.group;
              const inGroup = chapters.filter((ch) => ch.group === group.id);
              return (
                <div key={group.id} style={{ display: 'flex', flexDirection: 'column', gap: 3 }}>
                  <div className="group-header">
                    <span>▾ {resolveText(group.title) || group.id}</span>
                    <button
                      className="btn btn-sm"
                      style={{ padding: '1px 5px' }}
                      onClick={() => openNewChapterModal(group.id)}
                      title={uiLang === 'zh' ? `在「${resolveText(group.title) || group.id}」下新建章节` : 'New Chapter in Group'}
                    >
                      <Plus size={11} />
                    </button>
                  </div>
                  {inGroup.map(renderChapterRow)}
                </div>
              );
            });
          })()}
        </aside>

        <main className="canvas-wrap">
          <ReactFlow
            nodes={rfNodes}
            edges={edges}
            nodeTypes={nodeTypes}
            edgeTypes={edgeTypes}
            nodeOrigin={NODE_ORIGIN}
            connectionLineType={ConnectionLineType.Straight}
            onNodesChange={onNodesChange}
            onNodeDragStop={onNodeDragStop}
            onEdgesChange={onEdgesChange}
            onConnect={onConnect}
            onNodeDoubleClick={(_event, node) => {
              setSelectedQuestId(node.id);
              setInspectorOpen(true);
            }}
            onPaneClick={() => {
              setSelectedQuestId(null);
              setInspectorOpen(false);
            }}
            nodesDraggable
            fitView
            colorMode="dark"
          >
            <Background gap={24} color="#282d38" />
            <Controls />
            <MiniMap nodeColor="#3b82f6" maskColor="rgba(19, 21, 26, 0.7)" />
          </ReactFlow>

          {selectedQuest && !inspectorOpen && (() => {
            const curSize =
              Number.isFinite(selectedQuest.size) && selectedQuest.size! > 0 ? selectedQuest.size! : 1.0;
            return (
              <div className="selected-quest-bar">
                <span className="selected-quest-bar-title">
                  {resolveText(selectedQuest.title) || selectedQuest.id}
                </span>
                <code className="pill" style={{ fontSize: 10, color: 'var(--muted)' }}>
                  {selectedQuest.id}
                </code>
                <div style={{ display: 'inline-flex', alignItems: 'center', gap: 3 }}>
                  <button
                    className="btn btn-sm"
                    style={{ padding: '2px 6px' }}
                    disabled={curSize <= 0.5}
                    onClick={() => handleResizeQuest(selectedQuest.id, curSize - 0.1)}
                    title={uiLang === 'zh' ? '缩小 0.1' : 'Decrease size by 0.1'}
                  >
                    -
                  </button>
                  <button
                    className="btn btn-sm"
                    style={{ padding: '2px 6px', fontFamily: 'ui-monospace, monospace' }}
                    onClick={() => handleResizeQuest(selectedQuest.id, 1.0)}
                    title={uiLang === 'zh' ? '重置为 1.0x' : 'Reset to 1.0x'}
                  >
                    {curSize.toFixed(1)}x
                  </button>
                  <button
                    className="btn btn-sm"
                    style={{ padding: '2px 6px' }}
                    disabled={curSize >= 3.0}
                    onClick={() => handleResizeQuest(selectedQuest.id, curSize + 0.1)}
                    title={uiLang === 'zh' ? '放大 0.1' : 'Increase size by 0.1'}
                  >
                    +
                  </button>
                </div>
                <button className="btn btn-primary btn-sm" onClick={() => setInspectorOpen(true)}>
                  <Pencil size={11} /> {uiLang === 'zh' ? '编辑任务' : 'Edit Quest'}
                </button>
                <span style={{ fontSize: 11, color: 'var(--muted)' }}>
                  {uiLang === 'zh' ? '（双击编辑 · 顶部圆点拉线）' : '(double-click to edit · top dot to link)'}
                </span>
              </div>
            );
          })()}

          {status && (
            <div className={`status-banner ${status.kind}`} onClick={() => setStatus(null)}>
              {status.text}
            </div>
          )}
        </main>
      </div>

      {inspectorOpen && selectedQuest && chapter && (
        <InspectorPanel
          uiLang={uiLang}
          packLocale={packLocale}
          chapterId={chapter.id}
          quest={selectedQuest}
          allQuests={mergedAllQuests}
          rewardTableIds={(pack?.reward_tables ?? []).map((t) => t.id)}
          activeLangMap={packLocale === 'zh_cn' ? zhCn : enUs}
          resolveText={resolveText}
          onUpdateActiveLangEntry={handleActiveLangUpdate}
          onRenameId={handleRenameQuestId}
          onChange={(updated) => {
            mutateChapter((prev) => ({
              ...prev,
              quests: prev.quests.map((q) => (q.id === selectedQuest.id ? updated : q)),
            }));
          }}
          onDelete={() => {
            const targetId = selectedQuest.id;
            mutateChapter((prev) => ({
              ...prev,
              quests: prev.quests
                .filter((q) => q.id !== targetId)
                .map((q) => ({
                  ...q,
                  dependencies: (q.dependencies ?? []).filter((d) => d.id !== targetId),
                })),
            }));
            setInspectorOpen(false);
            setSelectedQuestId(null);
          }}
          onClose={() => setInspectorOpen(false)}
        />
      )}

      {langModalOpen && (
        <LangModal
          uiLang={uiLang}
          zhCn={zhCn}
          enUs={enUs}
          onSave={handleSaveLangModal}
          onClose={() => setLangModalOpen(false)}
        />
      )}

      {newQuestModalOpen && chapter && (
        <NewQuestModal
          uiLang={uiLang}
          packLocale={packLocale}
          chapterId={chapter.id}
          existingIds={new Set(chapter.quests.map((q) => q.id))}
          onCreate={handleCreateQuest}
          onClose={() => setNewQuestModalOpen(false)}
        />
      )}

      {newChapterModalOpen && (
        <NewChapterModal
          uiLang={uiLang}
          packLocale={packLocale}
          groups={pack?.chapter_groups ?? []}
          initialGroupId={newChapterInitialGroup}
          existingIds={new Set((pack?.chapters ?? []).map((c) => c.id))}
          onCreate={handleCreateChapter}
          onClose={() => setNewChapterModalOpen(false)}
        />
      )}

      {groupsModalOpen && (
        <ChapterGroupsModal
          uiLang={uiLang}
          packLocale={packLocale}
          groups={pack?.chapter_groups ?? []}
          chapters={pack?.chapters ?? []}
          zhCn={zhCn}
          enUs={enUs}
          resolveText={resolveText}
          onSave={handleSaveGroupsModal}
          onClose={() => setGroupsModalOpen(false)}
        />
      )}

      {editingChapter && (
        <ChapterEditModal
          uiLang={uiLang}
          packLocale={packLocale}
          chapter={editingChapter}
          groups={pack?.chapter_groups ?? []}
          zhCn={zhCn}
          enUs={enUs}
          onSave={handleSaveChapterModal}
          onDelete={handleDeleteChapterModal}
          onClose={() => setEditingChapter(null)}
        />
      )}
    </div>
  );
}
