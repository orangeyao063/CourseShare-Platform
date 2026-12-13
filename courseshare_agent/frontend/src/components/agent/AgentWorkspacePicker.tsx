import * as React from "react";
import { ChevronUp, CornerDownLeft, FolderOpen, HardDrive, Home, Loader2 } from "lucide-react";
import { toast } from "sonner";

import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle
} from "@/components/ui/dialog";
import { browseWorkspace, listWorkspaceRoots, type AgentWorkspaceEntry } from "@/services/agentService";
import { useAgentChatStore } from "@/stores/agentChatStore";

function baseName(path: string) {
  const parts = path.split(/[\\/]+/).filter(Boolean);
  return parts[parts.length - 1] ?? path;
}

/**
 * 项目空间选择器
 *
 * 浏览器碰不到磁盘，目录列表来自后端的 /agent/v1/workspace/browse；
 * 选中的路径会随每次提问与确认一起发给后端，文件类工具按它解析相对路径。
 *
 * 交互沿用桌面文件对话框的习惯：单击选中、双击进入，路径栏可直接粘贴路径跳转。
 */
export function AgentWorkspacePicker() {
  const workspace = useAgentChatStore((state) => state.workspace);
  const setWorkspace = useAgentChatStore((state) => state.setWorkspace);

  const [open, setOpen] = React.useState(false);
  const [roots, setRoots] = React.useState<AgentWorkspaceEntry[]>([]);
  const [current, setCurrent] = React.useState("");
  const [selected, setSelected] = React.useState("");
  const [parent, setParent] = React.useState<string | null>(null);
  const [entries, setEntries] = React.useState<AgentWorkspaceEntry[]>([]);
  const [loading, setLoading] = React.useState(false);
  const [draft, setDraft] = React.useState("");

  const load = React.useCallback(async (path?: string) => {
    setLoading(true);
    try {
      const data = await browseWorkspace(path);
      setCurrent(data.path);
      setDraft(data.path);
      setSelected(data.path);
      setParent(data.parent ?? null);
      setEntries(data.entries ?? []);
    } catch (error) {
      toast.error((error as Error).message || "读取目录失败");
    } finally {
      setLoading(false);
    }
  }, []);

  React.useEffect(() => {
    if (!open) return;
    listWorkspaceRoots()
      .then((data) => setRoots(data ?? []))
      .catch(() => setRoots([]));
    load(workspace || undefined);
  }, [open, workspace, load]);

  const apply = () => {
    const target = selected || current;
    if (!target) return;
    setWorkspace(target);
    setOpen(false);
    toast.success(`项目空间已切换到 ${baseName(target)}`);
  };

  const clear = () => {
    setWorkspace(null);
    setOpen(false);
    toast.success("已清除项目空间，文件工具将要求完整路径");
  };

  const jump = () => {
    const value = draft.trim();
    if (!value) return;
    load(value);
  };

  return (
    <>
      <button
        type="button"
        className="agent-head-btn"
        onClick={() => setOpen(true)}
        title={workspace || "选择项目空间"}
      >
        <FolderOpen className="h-3.5 w-3.5" strokeWidth={1.5} />
        <span className="agent-btn-glyph">{workspace ? baseName(workspace) : "项目空间"}</span>
      </button>

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-w-xl">
          <DialogHeader>
            <DialogTitle>选择项目空间</DialogTitle>
            <DialogDescription>
              选定后，让智能体新建或读取文件时可以直接说相对路径，例如「在 docs 下建一个 notes.md」。
            </DialogDescription>
          </DialogHeader>

          <div className="flex flex-wrap gap-2">
            {roots.map((root) => (
              <button
                key={root.path}
                type="button"
                onClick={() => load(root.path)}
                className="flex items-center gap-1.5 rounded-md border px-2 py-1 text-xs transition-colors hover:bg-accent"
                title={root.path}
              >
                {root.kind === "home" ? (
                  <Home className="h-3 w-3 opacity-60" strokeWidth={1.5} />
                ) : (
                  <HardDrive className="h-3 w-3 opacity-60" strokeWidth={1.5} />
                )}
                {root.name}
              </button>
            ))}
          </div>

          <div className="flex items-center gap-2 rounded-md border px-2 py-1.5 text-xs">
            <button
              type="button"
              onClick={() => parent && load(parent)}
              disabled={!parent || loading}
              className="rounded p-1 transition-colors hover:bg-accent disabled:opacity-40"
              title="上一级"
            >
              <ChevronUp className="h-3.5 w-3.5" strokeWidth={1.5} />
            </button>
            <input
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === "Enter") {
                  event.preventDefault();
                  jump();
                }
              }}
              spellCheck={false}
              placeholder="可直接粘贴完整路径后回车"
              className="min-w-0 flex-1 bg-transparent font-mono text-[11px] outline-none"
            />
            <button
              type="button"
              onClick={jump}
              disabled={loading || !draft.trim()}
              className="rounded p-1 transition-colors hover:bg-accent disabled:opacity-40"
              title="跳转到该路径"
            >
              <CornerDownLeft className="h-3.5 w-3.5" strokeWidth={1.5} />
            </button>
            {loading ? <Loader2 className="h-3.5 w-3.5 animate-spin opacity-60" /> : null}
          </div>

          <div className="max-h-72 overflow-y-auto rounded-md border">
            {entries.length === 0 && !loading ? (
              <div className="px-3 py-6 text-center text-xs opacity-60">这个目录下没有子目录</div>
            ) : null}
            {entries.map((entry) => (
              <button
                key={entry.path}
                type="button"
                onClick={() => setSelected(entry.path)}
                onDoubleClick={() => load(entry.path)}
                className={`flex w-full items-center gap-2 px-3 py-2 text-left text-xs transition-colors hover:bg-accent ${
                  selected === entry.path ? "bg-accent font-medium" : ""
                }`}
                title={`${entry.path}（双击进入）`}
              >
                <FolderOpen className="h-3.5 w-3.5 shrink-0 opacity-60" strokeWidth={1.5} />
                <span className="truncate">{entry.name}</span>
              </button>
            ))}
          </div>

          <div className="flex items-center justify-between gap-2 pt-1">
            <button
              type="button"
              onClick={clear}
              className="rounded-md px-2 py-1 text-xs opacity-70 transition-opacity hover:opacity-100"
            >
              清除空间
            </button>
            <div className="flex items-center gap-2">
              <span className="mr-1 max-w-[220px] truncate font-mono text-[11px] opacity-60" title={selected || current}>
                {selected || current}
              </span>
              <button
                type="button"
                onClick={() => setOpen(false)}
                className="rounded-md border px-3 py-1.5 text-xs transition-colors hover:bg-accent"
              >
                取消
              </button>
              <button
                type="button"
                onClick={apply}
                disabled={!selected && !current}
                className="rounded-md bg-primary px-3 py-1.5 text-xs text-primary-foreground transition-opacity hover:opacity-90 disabled:opacity-50"
              >
                就选这个目录
              </button>
            </div>
          </div>
        </DialogContent>
      </Dialog>
    </>
  );
}
