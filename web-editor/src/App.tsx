import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  applyNodeChanges,
  Background,
  Controls,
  MiniMap,
  ReactFlow,
  MarkerType,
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
  Plus,
  RefreshCw,
  Save,
  Settings2,
  Undo2,
  Redo2,
} from 'lucide-react';
import { api } from './api';
import { getInitialUiLang, t, type UiLang } from './i18n';
import type { Chapter, ChapterGroup, PackSummary, Quest } from './types';
import { QuestNode } from './components/QuestNode';
import { InspectorPanel } from './components/InspectorPanel';
import { LangModal } from './components/LangModal';
import { NewQuestModal } from './components/NewQuestModal';
import { ChapterGroupsModal, type ChapterOrderUpdate } from './components/ChapterGroupsModal';
import { ChapterEditModal } from './components/ChapterEditModal';
import { NewChapterModal } from './components/NewChapterModal';

const WORLD_SCALE = 56;
const nodeTypes = { quest: QuestNode };

function snapGrid(v: number): number {
  return Number.isFinite(v) ? Math.round(v * 2) / 2 : 0;
}

function normalizeChapter(ch: Chapter): Chapter {
  return {
    ...ch,
    quests: (ch.quests ?? []).map((q) => ({
      ...q,
      x: typeof q.x === 'number' && Number.isFinite(q.x) ? q.x : 0,
      y: typeof q.y === 'number' && Number.isFinite(q.y) ? q.y : 0,
      dependencies: q.dependencies ?? [],
      tasks: q.tasks ?? [],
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
  const [chapter, setChapter] = useState<Chapter | null>(null);
  const [rfNodes, setRfNodes] = useState<Node[]>([]);
  const [selectedQuestId, setSelectedQuestId] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const [status, setStatus] = useState<{ kind: 'ok' | 'error' | 'info'; text: string } | null>(null);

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
        const [p] = await Promise.all([api.getPack(), loadLangFiles()]);
        setPack(p);
        const targetId = preferredChapterId ?? p.chapters[0]?.id;
        if (targetId) {
          const ch = normalizeChapter(await api.getChapter(targetId));
          setChapter(ch);
          setSelectedQuestId(null);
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
        data: { quest: q, resolvedTitle: resolveText(q.title) || q.id, defaultShape: chapterDefaultShape },
      }));
    });
  }, [chapter, pack, resolveText]);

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

  const edges: Edge[] = useMemo(() => {
    if (!chapter) return [];
    const inChapter = new Set(chapter.quests.map((q) => q.id));
    const list: Edge[] = [];
    for (const q of chapter.quests) {
      for (const dep of q.dependencies ?? []) {
        if (inChapter.has(dep)) {
          list.push({
            id: `${dep}->${q.id}`,
            source: dep,
            target: q.id,
            markerEnd: { type: MarkerType.ArrowClosed, color: '#60a5fa' },
            style: { stroke: '#64748b', strokeWidth: 2 },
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
            dependencies: (q.dependencies ?? []).filter((dep) => !removeSet.has(`${dep}->${q.id}`)),
          })),
        };
      });
    },
    [mutateChapter]
  );

  const onConnect = useCallback(
    (conn: Connection) => {
      if (!conn.source || !conn.target || conn.source === conn.target) return;
      mutateChapter((prev) => ({
        ...prev,
        quests: prev.quests.map((q) => {
          if (q.id !== conn.target) return q;
          const deps = new Set(q.dependencies ?? []);
          deps.add(conn.source!);
          return { ...q, dependencies: Array.from(deps) };
        }),
      }));
    },
    [mutateChapter]
  );

  const handleCreateQuest = (
    fullId: string,
    localeTitle: string,
    iconItem: string,
    shape: string
  ) => {
    if (!chapter) return;
    const dotPrefix = `et_quest.${fullId.replace(/\//g, '.')}`;
    const idx = chapter.quests.length;
    const newQuest: Quest = {
      id: fullId,
      x: snapGrid((idx % 5) * 2.5),
      y: snapGrid(Math.floor(idx / 5) * 2.0),
      shape: shape || undefined,
      icon: iconItem ? { item: iconItem } : undefined,
      title: `@${dotPrefix}.title`,
      dependencies: selectedQuestId ? [selectedQuestId] : [],
      tasks: [],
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
            subtitle: rewriteRef(q.subtitle),
            description: (q.description ?? []).map((line) => rewriteRef(line) ?? line),
            tasks: q.tasks.map((task) => ({ ...task, title: rewriteRef(task.title) })),
          };
        }
        if (q.dependencies?.includes(oldId)) {
          return {
            ...q,
            dependencies: q.dependencies.map((d) => (d === oldId ? newId : d)),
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
    defaultShape: string
  ) => {
    const key = `et_quest.chapter.${id}.title`;
    const nextZh = packLocale === 'zh_cn' ? { ...zhCn, [key]: displayTitle } : zhCn;
    const nextEn = packLocale === 'en_us' ? { ...enUs, [key]: displayTitle } : enUs;
    const fresh: Chapter = {
      id,
      group: groupId,
      order_index: pack?.chapters.length ?? 0,
      title: `@${key}`,
      icon: iconItem ? { item: iconItem } : undefined,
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
          </div>

          {/* Grouped chapters */}
          {(pack?.chapter_groups ?? []).map((group) => {
            const inGroup = (pack?.chapters ?? []).filter((ch) => ch.group === group.id);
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
                {inGroup.map((ch) => (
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
                ))}
              </div>
            );
          })}

          {/* Ungrouped / Orphaned chapters */}
          {(() => {
            const groupIds = new Set((pack?.chapter_groups ?? []).map((g) => g.id));
            const ungrouped = (pack?.chapters ?? []).filter((ch) => !ch.group || !groupIds.has(ch.group));
            if (ungrouped.length === 0) return null;
            return (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 3 }}>
                <div className="group-header">
                  <span>▾ {uiLang === 'zh' ? '孤立 / 未分组' : 'Orphaned / Ungrouped'}</span>
                  <button
                    className="btn btn-sm"
                    style={{ padding: '1px 5px' }}
                    onClick={() => openNewChapterModal('')}
                    title={uiLang === 'zh' ? '新建未分组章节' : 'New Ungrouped Chapter'}
                  >
                    <Plus size={11} />
                  </button>
                </div>
                {ungrouped.map((ch) => (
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
                ))}
              </div>
            );
          })()}
        </aside>

        <main className="canvas-wrap">
          <ReactFlow
            nodes={rfNodes}
            edges={edges}
            nodeTypes={nodeTypes}
            onNodesChange={onNodesChange}
            onNodeDragStop={onNodeDragStop}
            onEdgesChange={onEdgesChange}
            onConnect={onConnect}
            onPaneClick={() => setSelectedQuestId(null)}
            nodesDraggable
            fitView
            colorMode="dark"
          >
            <Background gap={24} color="#282d38" />
            <Controls />
            <MiniMap nodeColor="#3b82f6" maskColor="rgba(19, 21, 26, 0.7)" />
          </ReactFlow>

          {status && (
            <div className={`status-banner ${status.kind}`} onClick={() => setStatus(null)}>
              {status.text}
            </div>
          )}
        </main>

        {selectedQuest && chapter && (
          <InspectorPanel
            uiLang={uiLang}
            packLocale={packLocale}
            quest={selectedQuest}
            rewardTableIds={(pack?.reward_tables ?? []).map((t) => t.id)}
            activeLangMap={packLocale === 'zh_cn' ? zhCn : enUs}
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
                    dependencies: (q.dependencies ?? []).filter((d) => d !== targetId),
                  })),
              }));
              setSelectedQuestId(null);
            }}
          />
        )}
      </div>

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
