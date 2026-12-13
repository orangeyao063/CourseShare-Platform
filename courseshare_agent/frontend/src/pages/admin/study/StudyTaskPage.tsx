import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import {
  BookOpen,
  Check,
  CheckCircle2,
  Copy,
  FileText,
  Loader2,
  Play,
  Plus,
  RefreshCw,
  RotateCcw,
  Sparkles,
  XCircle
} from "lucide-react";
import { toast } from "sonner";

import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Checkbox } from "@/components/ui/checkbox";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { MarkdownRenderer } from "@/components/chat/MarkdownRenderer";
import { RelativeTime } from "@/components/RelativeTime";
import { cn } from "@/lib/utils";
import { getErrorMessage } from "@/utils/error";
import {
  getDocuments,
  getKnowledgeBases,
  type KnowledgeBase,
  type KnowledgeDocument
} from "@/services/knowledgeService";
import {
  ACTION_LABELS,
  createStudyTask,
  getStudyTask,
  listStudyTasks,
  parseDocIds,
  parseExercises,
  parseOptions,
  retryStudyTask,
  type ExerciseItem,
  type StudyAction,
  type StudyTask
} from "@/services/studyService";

const QUESTION_TYPES = [
  { value: "single", label: "单选" },
  { value: "multiple", label: "多选" },
  { value: "judge", label: "判断" },
  { value: "short", label: "简答" }
];

const DIFFICULTIES = [
  { value: "easy", label: "偏易" },
  { value: "medium", label: "中等" },
  { value: "hard", label: "偏难" }
];

const ACTIONS: { value: StudyAction; label: string; hint: string }[] = [
  { value: "summarize", label: "内容总结", hint: "按资料分节提炼要点，末尾给重点速记" },
  { value: "rewrite", label: "生成资料", hint: "把要点扩写成一份可直接阅读的讲义" },
  { value: "exercise", label: "练习题", hint: "基于原文出选择题 / 判断题，附解析" }
];

const STATUS_META: Record<string, { label: string; className: string; icon: typeof CheckCircle2 }> = {
  PENDING: { label: "排队中", className: "text-amber-600", icon: Loader2 },
  RUNNING: { label: "生成中", className: "text-blue-600", icon: Loader2 },
  SUCCESS: { label: "已完成", className: "text-emerald-600", icon: CheckCircle2 },
  FAILED: { label: "失败", className: "text-destructive", icon: XCircle }
};

function formatDuration(ms?: number | null) {
  if (!ms || ms <= 0) {
    return "-";
  }
  if (ms < 1000) {
    return `${ms}ms`;
  }
  const seconds = Math.round(ms / 1000);
  return seconds < 60 ? `${seconds}秒` : `${Math.floor(seconds / 60)}分${seconds % 60}秒`;
}

export function StudyTaskPage() {
  const [tasks, setTasks] = useState<StudyTask[]>([]);
  const [activeId, setActiveId] = useState<string>("");
  const [active, setActive] = useState<StudyTask | null>(null);
  const [loading, setLoading] = useState(true);
  const [createOpen, setCreateOpen] = useState(false);

  const loadTasks = useCallback(async (keepActive = true) => {
    try {
      const data = await listStudyTasks(40);
      setTasks(data);
      if (keepActive && !activeId && data.length > 0) {
        setActiveId(data[0].id);
        setActive(data[0]);
      }
    } catch (error) {
      toast.error(getErrorMessage(error, "加载任务列表失败"));
    } finally {
      setLoading(false);
    }
  }, [activeId]);

  useEffect(() => {
    loadTasks(false);
    // 只在首次挂载时拉一次列表
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!activeId) {
      setActive(null);
      return;
    }
    let cancelled = false;
    getStudyTask(activeId)
      .then((task) => {
        if (!cancelled) {
          setActive(task);
        }
      })
      .catch((error) => toast.error(getErrorMessage(error, "加载任务详情失败")));
    return () => {
      cancelled = true;
    };
  }, [activeId]);

  // 只轮询未结束的任务，完成即停
  useEffect(() => {
    if (!active || (active.status !== "RUNNING" && active.status !== "PENDING")) {
      return;
    }
    const timer = window.setTimeout(async () => {
      try {
        const next = await getStudyTask(active.id);
        setActive(next);
        setTasks((prev) => prev.map((item) => (item.id === next.id ? next : item)));
      } catch {
        // 轮询失败不打扰用户，等下一轮
      }
    }, 3000);
    return () => window.clearTimeout(timer);
  }, [active]);

  const handleRetry = async (task: StudyTask) => {
    try {
      await retryStudyTask(task.id);
      toast.success("已重新提交");
      const next = await getStudyTask(task.id);
      setActive(next);
      setTasks((prev) => prev.map((item) => (item.id === next.id ? next : item)));
    } catch (error) {
      toast.error(getErrorMessage(error, "重试失败"));
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold">资料加工</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            选多份已入库的资料，让本地模型做总结、写讲义或出练习题。全程在本机完成。
          </p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" size="sm" onClick={() => loadTasks()}>
            <RefreshCw className="mr-1 h-4 w-4" />
            刷新
          </Button>
          <Button size="sm" onClick={() => setCreateOpen(true)}>
            <Plus className="mr-1 h-4 w-4" />
            新建任务
          </Button>
        </div>
      </div>

      <div className="grid gap-4 lg:grid-cols-[300px_1fr]">
        <Card className="h-fit">
          <CardContent className="p-2">
            {loading ? (
              <div className="flex items-center justify-center py-10 text-sm text-muted-foreground">
                <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                加载中
              </div>
            ) : tasks.length === 0 ? (
              <div className="px-3 py-10 text-center text-sm text-muted-foreground">
                还没有任务，点右上角「新建任务」开始
              </div>
            ) : (
              <div className="max-h-[calc(100vh-240px)] space-y-1 overflow-auto">
                {tasks.map((task) => {
                  const meta = STATUS_META[task.status] ?? STATUS_META.PENDING;
                  const Icon = meta.icon;
                  return (
                    <button
                      key={task.id}
                      type="button"
                      onClick={() => setActiveId(task.id)}
                      className={cn(
                        "w-full rounded-md px-3 py-2 text-left transition-colors hover:bg-accent",
                        activeId === task.id && "bg-accent"
                      )}
                    >
                      <div className="flex items-center gap-2">
                        <Icon
                          className={cn(
                            "h-3.5 w-3.5 shrink-0",
                            meta.className,
                            (task.status === "RUNNING" || task.status === "PENDING") && "animate-spin"
                          )}
                        />
                        <span className="truncate text-sm font-medium">{task.title || "未命名任务"}</span>
                      </div>
                      <div className="mt-1 flex items-center justify-between text-xs text-muted-foreground">
                        <span>{ACTION_LABELS[task.action] ?? task.action}</span>
                        <RelativeTime value={task.createTime} />
                      </div>
                    </button>
                  );
                })}
              </div>
            )}
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-5">
            {!active ? (
              <div className="flex flex-col items-center justify-center py-24 text-muted-foreground">
                <BookOpen className="mb-3 h-8 w-8 opacity-40" />
                <p className="text-sm">从左侧选一个任务查看结果</p>
              </div>
            ) : (
              <TaskDetail task={active} onRetry={() => handleRetry(active)} />
            )}
          </CardContent>
        </Card>
      </div>

      <CreateTaskDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        onCreated={async (taskId) => {
          await loadTasks();
          setActiveId(taskId);
        }}
      />
    </div>
  );
}

function TaskDetail({ task, onRetry }: { task: StudyTask; onRetry: () => void }) {
  const meta = STATUS_META[task.status] ?? STATUS_META.PENDING;
  const Icon = meta.icon;
  const options = parseOptions(task);
  const docIds = parseDocIds(task);
  const exercises = useMemo(() => parseExercises(task.result), [task.result]);
  const [copied, setCopied] = useState(false);

  const handleCopy = async () => {
    if (!task.result) {
      return;
    }
    try {
      await navigator.clipboard.writeText(task.result);
      setCopied(true);
      toast.success("已复制到剪贴板");
      window.setTimeout(() => setCopied(false), 1500);
    } catch {
      toast.error("复制失败，请手动选择内容");
    }
  };

  const progress =
    task.status === "RUNNING" && task.totalSegments
      ? Math.round(((task.doneSegments ?? 0) / task.totalSegments) * 100)
      : 0;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-3 border-b pb-4">
        <div className="min-w-0">
          <h2 className="truncate text-base font-semibold">{task.title || "未命名任务"}</h2>
          <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted-foreground">
            <span className="inline-flex items-center gap-1">
              <Icon
                className={cn(
                  "h-3.5 w-3.5",
                  meta.className,
                  (task.status === "RUNNING" || task.status === "PENDING") && "animate-spin"
                )}
              />
              {meta.label}
            </span>
            <span>{ACTION_LABELS[task.action] ?? task.action}</span>
            <span>{docIds.length} 份资料</span>
            {task.action === "exercise" && <span>{options.questionCount ?? 10} 题</span>}
            <span>耗时 {formatDuration(task.durationMs)}</span>
            <span>模型 {task.model || "-"}</span>
          </div>
        </div>
        {task.status === "FAILED" && (
          <Button variant="outline" size="sm" onClick={onRetry}>
            <RotateCcw className="mr-1 h-4 w-4" />
            重试
          </Button>
        )}
        {task.status === "SUCCESS" && !!task.result && (
          <Button variant="outline" size="sm" onClick={handleCopy}>
            {copied ? <Check className="mr-1 h-4 w-4" /> : <Copy className="mr-1 h-4 w-4" />}
            {copied ? "已复制" : "复制结果"}
          </Button>
        )}
        {/* 出题成功后题目已落库，给一条去题库的路，否则用户只能复制这段 JSON */}
        {task.status === "SUCCESS" && task.action === "exercise" && (
          <Button variant="outline" size="sm" asChild>
            <Link to="/admin/exercise-sets">
              <BookOpen className="mr-1 h-4 w-4" />
              去题库
            </Link>
          </Button>
        )}
      </div>

      {(task.status === "RUNNING" || task.status === "PENDING") && (
        <div className="space-y-2">
          <div className="flex items-center justify-between text-xs text-muted-foreground">
            <span>
              正在逐段提炼：{task.doneSegments ?? 0} / {task.totalSegments ?? 0} 段
            </span>
            <span>{progress}%</span>
          </div>
          <div className="h-1.5 w-full overflow-hidden rounded-full bg-muted">
            <div
              className="h-full rounded-full bg-blue-500 transition-all"
              style={{ width: `${Math.max(progress, 4)}%` }}
            />
          </div>
          <p className="text-xs text-muted-foreground">
            本地 8B 模型逐段处理，每段约 15-30 秒，多份资料会更久。可以离开这个页面，回来还能看到进度。
          </p>
        </div>
      )}

      {task.status === "FAILED" && (
        <div className="rounded-md border border-destructive/40 bg-destructive/5 p-3 text-sm text-destructive">
          {task.errorMsg || "任务执行失败"}
        </div>
      )}

      {task.status === "SUCCESS" && (
        <>
          {exercises.length > 0 ? (
            <div className="space-y-3">
              <div className="flex items-center gap-2 text-sm text-muted-foreground">
                <Sparkles className="h-4 w-4" />
                共 {exercises.length} 道题，答案已按选项对齐
              </div>
              {exercises.map((item, index) => (
                <ExerciseCard key={`${item.stem}-${index}`} item={item} index={index} />
              ))}
            </div>
          ) : (
            <div className="prose prose-sm max-w-none dark:prose-invert">
              <MarkdownRenderer content={task.result || ""} />
            </div>
          )}
        </>
      )}
    </div>
  );
}

function ExerciseCard({ item, index }: { item: ExerciseItem; index: number }) {
  const [showAnswer, setShowAnswer] = useState(false);
  const letter = (i: number) => String.fromCharCode(65 + i);
  const multi = ["multi", "multiple", "multi_choice"].includes(item.type);
  const typeLabel =
    item.type === "judge"
      ? "判断"
      : multi
        ? "多选"
        : item.type === "short"
          ? "简答"
          : "单选";

  const answerText = multi
    ? (item.answerIndexes?.length ?? 0) >= 2 ? item.answer : "历史题目缺少完整参考答案"
    : item.answerIndex >= 0 && item.options[item.answerIndex]
      ? `${letter(item.answerIndex)}. ${item.options[item.answerIndex]}`
      : item.answer;

  return (
    <div className="rounded-lg border p-4">
      <div className="flex items-start gap-2">
        <span className="mt-0.5 shrink-0 rounded bg-muted px-1.5 py-0.5 text-xs text-muted-foreground">
          {typeLabel}
        </span>
        <p className="text-sm font-medium leading-relaxed">
          {index + 1}. {item.stem}
        </p>
      </div>

      <div className="mt-3 space-y-1.5">
        {item.options.map((option, optionIndex) => (
          <div
            key={`${option}-${optionIndex}`}
            className={cn(
              "flex items-start gap-2 rounded-md border px-3 py-2 text-sm",
              showAnswer && (multi ? item.answerIndexes?.includes(optionIndex) : optionIndex === item.answerIndex)
                ? "border-emerald-500/50 bg-emerald-500/10"
                : "border-border"
            )}
          >
            <span className="font-medium text-muted-foreground">{letter(optionIndex)}.</span>
            <span>{option}</span>
          </div>
        ))}
      </div>

      <div className="mt-3 flex flex-wrap items-center gap-2">
        <Button variant="outline" size="sm" onClick={() => setShowAnswer((value) => !value)}>
          {showAnswer ? "收起答案" : "查看答案"}
        </Button>
        {showAnswer && <span className="text-sm text-emerald-600">正确答案：{answerText}</span>}
      </div>

      {showAnswer && item.explanation && (
        <p className="mt-2 rounded-md bg-muted/60 px-3 py-2 text-sm text-muted-foreground">
          解析：{item.explanation}
        </p>
      )}
    </div>
  );
}

function CreateTaskDialog({
  open,
  onOpenChange,
  onCreated
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onCreated: (taskId: string) => void;
}) {
  const [bases, setBases] = useState<KnowledgeBase[]>([]);
  const [kbId, setKbId] = useState<string>("");
  const [documents, setDocuments] = useState<KnowledgeDocument[]>([]);
  const [selected, setSelected] = useState<string[]>([]);
  const [keyword, setKeyword] = useState("");
  const [loadingDocs, setLoadingDocs] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [action, setAction] = useState<StudyAction>("summarize");
  const [questionCount, setQuestionCount] = useState(10);
  const [questionTypes, setQuestionTypes] = useState<string[]>(["single", "judge"]);
  const [difficulty, setDifficulty] = useState("medium");
  const [requirement, setRequirement] = useState("");

  useEffect(() => {
    if (!open) {
      return;
    }
    getKnowledgeBases(1, 100)
      .then((data) => {
        setBases(data);
        if (!kbId && data.length > 0) {
          setKbId(data[0].id);
        }
      })
      .catch((error) => toast.error(getErrorMessage(error, "加载知识库失败")));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  useEffect(() => {
    if (!open || !kbId) {
      return;
    }
    setLoadingDocs(true);
    setSelected([]);
    getDocuments(kbId, { size: 200 })
      .then((data) => setDocuments(data.filter((doc) => (doc.chunkCount ?? 0) > 0)))
      .catch((error) => toast.error(getErrorMessage(error, "加载资料失败")))
      .finally(() => setLoadingDocs(false));
  }, [open, kbId]);

  const filtered = useMemo(() => {
    const text = keyword.trim().toLowerCase();
    if (!text) {
      return documents;
    }
    return documents.filter((doc) => doc.docName.toLowerCase().includes(text));
  }, [documents, keyword]);

  const toggleDoc = (id: string) => {
    setSelected((prev) => (prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]));
  };

  const toggleType = (value: string) => {
    setQuestionTypes((prev) => (prev.includes(value) ? prev.filter((item) => item !== value) : [...prev, value]));
  };

  const reset = () => {
    setSelected([]);
    setKeyword("");
    setRequirement("");
    setAction("summarize");
    setQuestionCount(10);
    setQuestionTypes(["single", "judge"]);
    setDifficulty("medium");
  };

  const submit = async () => {
    if (selected.length === 0) {
      toast.error("请至少勾选一份资料");
      return;
    }
    if (action === "exercise" && questionTypes.length === 0) {
      toast.error("请至少选一种题型");
      return;
    }
    setSubmitting(true);
    try {
      const taskId = await createStudyTask({
        docIds: selected,
        action,
        questionCount,
        questionTypes,
        difficulty,
        requirement: requirement.trim() || undefined
      });
      toast.success("任务已提交，正在生成");
      onOpenChange(false);
      reset();
      onCreated(taskId);
    } catch (error) {
      toast.error(getErrorMessage(error, "创建任务失败"));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>新建资料加工任务</DialogTitle>
          <DialogDescription>
            可跨资料勾选多份，模型会按资料分别提炼后再汇总。只有已完成分块的资料才可选。
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label>知识库</Label>
              <Select value={kbId} onValueChange={setKbId}>
                <SelectTrigger>
                  <SelectValue placeholder="选择知识库" />
                </SelectTrigger>
                <SelectContent>
                  {bases.map((item) => (
                    <SelectItem key={item.id} value={item.id}>
                      {item.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label>搜索资料</Label>
              <Input value={keyword} onChange={(event) => setKeyword(event.target.value)} placeholder="按名称过滤" />
            </div>
          </div>

          <div className="space-y-1.5">
            <div className="flex items-center justify-between">
              <Label>选择资料（已选 {selected.length} 份）</Label>
              <button
                type="button"
                className="text-xs text-muted-foreground hover:underline"
                onClick={() => setSelected(filtered.map((doc) => doc.id))}
              >
                全选当前列表
              </button>
            </div>
            <div className="max-h-52 overflow-auto rounded-md border p-1">
              {loadingDocs ? (
                <div className="flex items-center justify-center py-8 text-sm text-muted-foreground">
                  <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                  加载中
                </div>
              ) : filtered.length === 0 ? (
                <div className="px-3 py-8 text-center text-sm text-muted-foreground">
                  这个知识库还没有已分块的资料，先去上传并完成分块
                </div>
              ) : (
                filtered.map((doc) => (
                  <label
                    key={doc.id}
                    className="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 hover:bg-accent"
                  >
                    <Checkbox checked={selected.includes(doc.id)} onCheckedChange={() => toggleDoc(doc.id)} />
                    <FileText className="h-3.5 w-3.5 shrink-0 text-muted-foreground" />
                    <span className="truncate text-sm">{doc.docName}</span>
                    <span className="ml-auto shrink-0 text-xs text-muted-foreground">
                      {doc.chunkCount ?? 0} 块
                    </span>
                  </label>
                ))
              )}
            </div>
          </div>

          <div className="space-y-1.5">
            <Label>动作</Label>
            <div className="grid gap-2 sm:grid-cols-3">
              {ACTIONS.map((item) => (
                <button
                  key={item.value}
                  type="button"
                  onClick={() => setAction(item.value)}
                  className={cn(
                    "rounded-md border p-3 text-left transition-colors",
                    action === item.value ? "border-primary bg-accent" : "hover:bg-accent/50"
                  )}
                >
                  <div className="text-sm font-medium">{item.label}</div>
                  <div className="mt-1 text-xs text-muted-foreground">{item.hint}</div>
                </button>
              ))}
            </div>
          </div>

          {action === "exercise" && (
            <div className="grid gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <Label>题目数量</Label>
                <Input
                  type="number"
                  min={1}
                  max={50}
                  value={questionCount}
                  onChange={(event) => setQuestionCount(Number(event.target.value) || 10)}
                />
              </div>
              <div className="space-y-1.5">
                <Label>难度</Label>
                <Select value={difficulty} onValueChange={setDifficulty}>
                  <SelectTrigger>
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    {DIFFICULTIES.map((item) => (
                      <SelectItem key={item.value} value={item.value}>
                        {item.label}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-1.5 sm:col-span-2">
                <Label>题型</Label>
                <div className="flex flex-wrap gap-3">
                  {QUESTION_TYPES.map((item) => (
                    <label key={item.value} className="flex cursor-pointer items-center gap-1.5 text-sm">
                      <Checkbox
                        checked={questionTypes.includes(item.value)}
                        onCheckedChange={() => toggleType(item.value)}
                      />
                      {item.label}
                    </label>
                  ))}
                </div>
              </div>
            </div>
          )}

          <div className="space-y-1.5">
            <Label>额外要求（可选）</Label>
            <Textarea
              rows={2}
              value={requirement}
              onChange={(event) => setRequirement(event.target.value)}
              placeholder="例如：重点覆盖第三章；每题给出解析；面向零基础学生"
            />
          </div>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button onClick={submit} disabled={submitting}>
            {submitting ? <Loader2 className="mr-1 h-4 w-4 animate-spin" /> : <Play className="mr-1 h-4 w-4" />}
            开始生成
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
