import { useCallback, useEffect, useState } from "react";
import {
  AlertTriangle,
  CheckCircle2,
  Download,
  FileQuestion,
  Loader2,
  RefreshCw,
  Trash2,
  XCircle
} from "lucide-react";
import { toast } from "sonner";

import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import { getErrorMessage } from "@/utils/error";
import {
  deleteExercise,
  deleteExerciseSet,
  downloadExerciseSetMarkdown,
  getExerciseSet,
  listExerciseSets,
  markExerciseDisabled,
  type ExerciseSetDetail,
  type ExerciseSetItem,
  type ExerciseVO
} from "@/services/studyService";

function formatTime(value?: string | null): string {
  if (!value) {
    return "";
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "" : date.toLocaleString();
}

/**
 * 题库：资料加工出题后的结构化产出
 * <p>
 * 与「资料加工」分开的原因：那个页面管的是任务过程（跑没跑完、跑到第几段），
 * 这个页面管的是结果能不能用（题目对不对、要不要删、怎么发出去）。
 */
export function ExerciseSetPage() {
  const [sets, setSets] = useState<ExerciseSetItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [activeId, setActiveId] = useState<string | null>(null);
  const [detail, setDetail] = useState<ExerciseSetDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [busyId, setBusyId] = useState<string | null>(null);

  const loadSets = useCallback(async () => {
    setLoading(true);
    try {
      const list = await listExerciseSets(50);
      setSets(list);
      setActiveId((current) => {
        if (current && list.some((item) => item.id === current)) {
          return current;
        }
        return list[0]?.id ?? null;
      });
    } catch (error) {
      toast.error(getErrorMessage(error, "题库加载失败"));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadSets();
  }, [loadSets]);

  const loadDetail = useCallback(async (setId: string) => {
    setDetailLoading(true);
    try {
      const data = await getExerciseSet(setId);
      setDetail(data);
    } catch (error) {
      toast.error(getErrorMessage(error, "套卷加载失败"));
      setDetail(null);
    } finally {
      setDetailLoading(false);
    }
  }, []);

  useEffect(() => {
    if (activeId) {
      void loadDetail(activeId);
    } else {
      setDetail(null);
    }
  }, [activeId, loadDetail]);

  const handleExport = async () => {
    if (!detail) {
      return;
    }
    try {
      await downloadExerciseSetMarkdown(detail.id, detail.title);
      toast.success("已导出 Markdown");
    } catch (error) {
      toast.error(getErrorMessage(error, "导出失败"));
    }
  };

  const handleToggleDisabled = async (exercise: ExerciseVO) => {
    setBusyId(exercise.id);
    try {
      await markExerciseDisabled(exercise.id, !exercise.disabled);
      await loadDetail(detail!.id);
      await loadSets();
      toast.success(exercise.disabled ? "已恢复这道题" : "已标记为废题");
    } catch (error) {
      toast.error(getErrorMessage(error, "操作失败"));
    } finally {
      setBusyId(null);
    }
  };

  const handleDeleteExercise = async (exercise: ExerciseVO) => {
    if (!window.confirm("删除这道题？删掉后不可恢复。")) {
      return;
    }
    setBusyId(exercise.id);
    try {
      await deleteExercise(exercise.id);
      await loadDetail(detail!.id);
      await loadSets();
      toast.success("已删除");
    } catch (error) {
      toast.error(getErrorMessage(error, "删除失败"));
    } finally {
      setBusyId(null);
    }
  };

  const handleDeleteSet = async () => {
    if (!detail) {
      return;
    }
    if (!window.confirm(`删除套卷「${detail.title || "未命名"}」及其中全部题目？`)) {
      return;
    }
    try {
      await deleteExerciseSet(detail.id);
      toast.success("套卷已删除");
      setDetail(null);
      await loadSets();
    } catch (error) {
      toast.error(getErrorMessage(error, "删除失败"));
    }
  };

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold">题库</h1>
          <p className="text-muted-foreground mt-1 text-sm">
            资料加工选择「练习题」后，题目会落在这里，可改、可删、可导出。
          </p>
        </div>
        <Button variant="outline" size="sm" onClick={() => void loadSets()} disabled={loading}>
          {loading ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <RefreshCw className="mr-2 h-4 w-4" />}
          刷新
        </Button>
      </div>

      <div className="flex min-h-0 flex-1 gap-4">
        {/* 套卷列表 */}
        <Card className="w-72 shrink-0 overflow-hidden">
          <CardContent className="h-full overflow-y-auto p-2">
            {loading && (
              <div className="text-muted-foreground flex items-center justify-center py-10 text-sm">
                <Loader2 className="mr-2 h-4 w-4 animate-spin" /> 加载中
              </div>
            )}
            {!loading && sets.length === 0 && (
              <div className="text-muted-foreground flex flex-col items-center justify-center gap-2 px-4 py-12 text-center text-sm">
                <FileQuestion className="h-8 w-8 opacity-40" />
                <span>还没有题库</span>
                <span className="text-xs opacity-70">去「资料加工」选一份课件，动作选「练习题」</span>
              </div>
            )}
            {sets.map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() => setActiveId(item.id)}
                className={cn(
                  "mb-1 w-full rounded-md px-3 py-2 text-left transition-colors",
                  activeId === item.id ? "bg-muted font-medium" : "hover:bg-muted/60"
                )}
              >
                <div className="truncate text-sm">{item.title || "未命名套卷"}</div>
                <div className="text-muted-foreground mt-1 flex items-center gap-2 text-xs">
                  <span>{item.questionCount ?? 0} 题</span>
                  {item.typeSummary && <span className="truncate">{item.typeSummary}</span>}
                </div>
                <div className="text-muted-foreground mt-0.5 text-xs opacity-70">{formatTime(item.createTime)}</div>
              </button>
            ))}
          </CardContent>
        </Card>

        {/* 套卷详情 */}
        <Card className="min-w-0 flex-1 overflow-hidden">
          <CardContent className="flex h-full flex-col gap-3 overflow-y-auto p-4">
            {!activeId && (
              <div className="text-muted-foreground flex h-full items-center justify-center text-sm">
                左侧选择一套题查看
              </div>
            )}
            {activeId && detailLoading && (
              <div className="text-muted-foreground flex items-center justify-center py-16 text-sm">
                <Loader2 className="mr-2 h-4 w-4 animate-spin" /> 加载中
              </div>
            )}
            {activeId && !detailLoading && detail && (
              <>
                <div className="flex flex-wrap items-center justify-between gap-2 border-b pb-3">
                  <div className="min-w-0">
                    <h2 className="truncate text-base font-semibold">{detail.title || "未命名套卷"}</h2>
                    <div className="text-muted-foreground mt-1 text-xs">
                      共 {detail.questionCount ?? 0} 题 · {formatTime(detail.createTime)}
                      {detail.model ? ` · ${detail.model}` : ""}
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    <Button size="sm" onClick={() => void handleExport()}>
                      <Download className="mr-2 h-4 w-4" /> 导出 Markdown
                    </Button>
                    <Button variant="outline" size="sm" onClick={() => void handleDeleteSet()}>
                      <Trash2 className="mr-2 h-4 w-4" /> 删除套卷
                    </Button>
                  </div>
                </div>

                <div className="flex flex-col gap-3">
                  {detail.exercises.map((exercise) => (
                    <ExerciseCard
                      key={exercise.id}
                      exercise={exercise}
                      busy={busyId === exercise.id}
                      onToggleDisabled={handleToggleDisabled}
                      onDelete={handleDeleteExercise}
                    />
                  ))}
                </div>
              </>
            )}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}

function ExerciseCard({
  exercise,
  busy,
  onToggleDisabled,
  onDelete
}: {
  exercise: ExerciseVO;
  busy: boolean;
  onToggleDisabled: (exercise: ExerciseVO) => void;
  onDelete: (exercise: ExerciseVO) => void;
}) {
  return (
    <div
      className={cn(
        "rounded-lg border p-4 transition-opacity",
        exercise.disabled && "opacity-50"
      )}
    >
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0 flex-1">
          <div className="mb-2 flex items-center gap-2">
            <span className="text-muted-foreground text-xs font-medium">第 {exercise.seq} 题</span>
            <span className="bg-muted rounded px-1.5 py-0.5 text-xs">{exercise.typeName}</span>
            {exercise.disabled && (
              <span className="flex items-center gap-1 text-xs text-amber-600">
                <AlertTriangle className="h-3 w-3" /> 已标记废题
              </span>
            )}
          </div>
          <p className={cn("text-sm leading-relaxed", exercise.disabled && "line-through")}>{exercise.stem}</p>
          {exercise.options.length > 0 && (
            <ul className="mt-2 space-y-1">
              {exercise.options.map((option, index) => {
                const isAnswer = exercise.type === "multi" ? exercise.answerIndexes?.includes(index) : exercise.answerIndex === index;
                return (
                  <li
                    key={`${exercise.id}-${index}`}
                    className={cn(
                      "flex items-start gap-2 rounded px-2 py-1 text-sm",
                      isAnswer && "bg-emerald-50 text-emerald-700"
                    )}
                  >
                    <span className="text-muted-foreground shrink-0">
                      {exercise.type === "judge" ? "·" : `${String.fromCharCode(65 + index)}.`}
                    </span>
                    <span>{option}</span>
                    {isAnswer && <CheckCircle2 className="mt-0.5 h-3.5 w-3.5 shrink-0" />}
                  </li>
                );
              })}
            </ul>
          )}
          {exercise.explanation && (
            <p className="text-muted-foreground mt-2 border-l-2 pl-2 text-xs leading-relaxed">
              解析：{exercise.explanation}
            </p>
          )}
        </div>
        <div className="flex shrink-0 flex-col gap-1">
          <Button
            variant="ghost"
            size="sm"
            disabled={busy}
            onClick={() => onToggleDisabled(exercise)}
          >
            {exercise.disabled ? <CheckCircle2 className="h-4 w-4" /> : <XCircle className="h-4 w-4" />}
          </Button>
          <Button variant="ghost" size="sm" disabled={busy} onClick={() => onDelete(exercise)}>
            <Trash2 className="h-4 w-4" />
          </Button>
        </div>
      </div>
    </div>
  );
}
