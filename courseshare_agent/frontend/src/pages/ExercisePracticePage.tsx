import { useCallback, useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { ArrowLeft, BookOpen, CheckCircle2, Download, FileQuestion, Loader2, RefreshCw, RotateCcw, XCircle } from "lucide-react";
import { toast } from "sonner";

import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import { getErrorMessage } from "@/utils/error";
import {
  downloadExerciseSetMarkdown,
  getExerciseSet,
  listExerciseSets,
  type ExerciseSetDetail,
  type ExerciseSetItem,
  type ExerciseVO
} from "@/services/studyService";

/**
 * 题库（用户端）
 * <p>
 * 与管理端的区别：管理端管的是「这批题能不能用」（删题、标废题、清套卷），
 * 这里管的是「我要不要现在做一遍」——点选项即时判分、给了对错再展示解析。
 * 所以两边共用同一套接口，但不共用页面。
 */
export function ExercisePracticePage() {
  const navigate = useNavigate();
  const [sets, setSets] = useState<ExerciseSetItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [activeId, setActiveId] = useState<string | null>(null);
  const [detail, setDetail] = useState<ExerciseSetDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  /** 题目ID → 选中的选项下标；只记录已作答的题 */
  const [picked, setPicked] = useState<Record<string, number[]>>({});
  const [confirmed, setConfirmed] = useState<Record<string, boolean>>({});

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

  useEffect(() => {
    if (!activeId) {
      setDetail(null);
      return;
    }
    let alive = true;
    setDetailLoading(true);
    setPicked({});
    setConfirmed({});
    getExerciseSet(activeId)
      .then((data) => {
        if (alive) {
          setDetail(data);
        }
      })
      .catch((error) => {
        if (alive) {
          toast.error(getErrorMessage(error, "套卷加载失败"));
          setDetail(null);
        }
      })
      .finally(() => {
        if (alive) {
          setDetailLoading(false);
        }
      });
    return () => {
      alive = false;
    };
  }, [activeId]);

  const exercises = useMemo(
    () => (detail?.exercises ?? []).filter((exercise) => !exercise.disabled),
    [detail]
  );


  const answered = Object.keys(confirmed).length;
  const correct = exercises.filter((exercise) =>
    confirmed[exercise.id] && matchesAnswer(exercise, picked[exercise.id] ?? [])
  ).length;

  const handlePick = (exercise: ExerciseVO, index: number) => {
    if (confirmed[exercise.id]) return;
    if (exercise.type !== "multi") {
      setPicked((prev) => ({ ...prev, [exercise.id]: [index] }));
      setConfirmed((prev) => ({ ...prev, [exercise.id]: true }));
      return;
    }
    setPicked((prev) => {
      const choices = prev[exercise.id] ?? [];
      return {
        ...prev,
        [exercise.id]: choices.includes(index) ? choices.filter((value) => value !== index) : [...choices, index]
      };
    });
  };

  const resetPractice = () => {
    setPicked({});
    setConfirmed({});
  };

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

  return (
    <div className="mx-auto flex h-full w-full max-w-4xl flex-col gap-4 overflow-y-auto p-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-semibold">
            <button
              type="button"
              onClick={() => navigate("/chat")}
              className="text-muted-foreground hover:text-foreground mr-1 transition-colors"
              aria-label="返回对话"
            >
              <ArrowLeft className="h-5 w-5" />
            </button>
            <BookOpen className="h-5 w-5" /> 题库
          </h1>
          <p className="text-muted-foreground mt-1 text-sm">
            来自课程资料的练习题，多选题选完后提交查看解析。
          </p>
        </div>
        <Button variant="outline" size="sm" onClick={() => void loadSets()} disabled={loading}>
          {loading ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <RefreshCw className="mr-2 h-4 w-4" />}
          刷新
        </Button>
      </div>

      {loading && (
        <div className="text-muted-foreground flex items-center justify-center py-16 text-sm">
          <Loader2 className="mr-2 h-4 w-4 animate-spin" /> 加载中
        </div>
      )}

      {!loading && sets.length === 0 && (
        <Card>
          <CardContent className="text-muted-foreground flex flex-col items-center justify-center gap-2 py-16 text-sm">
            <FileQuestion className="h-10 w-10 opacity-40" />
            <span>还没有可练习的题目</span>
            <span className="text-xs opacity-70">让管理员在「资料加工」里对课程资料生成练习题</span>
          </CardContent>
        </Card>
      )}

      {!loading && sets.length > 0 && (
        <>
          {/* 套卷切换：横向胶囊，比左侧栏更适合手机窄屏 */}
          <div className="flex flex-wrap gap-2">
            {sets.map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() => setActiveId(item.id)}
                className={cn(
                  "rounded-full border px-3 py-1.5 text-sm transition-colors",
                  activeId === item.id
                    ? "border-primary bg-primary text-primary-foreground"
                    : "hover:bg-muted"
                )}
              >
                {item.title || "未命名套卷"}
                <span className="ml-1.5 opacity-70">{item.questionCount ?? 0} 题</span>
              </button>
            ))}
          </div>

          {detailLoading && (
            <div className="text-muted-foreground flex items-center justify-center py-16 text-sm">
              <Loader2 className="mr-2 h-4 w-4 animate-spin" /> 加载题目
            </div>
          )}

          {!detailLoading && detail && (
            <>
              <div className="bg-muted/40 flex flex-wrap items-center justify-between gap-3 rounded-lg px-4 py-2.5">
                <div className="text-sm">
                  已答 <span className="font-medium">{answered}</span> / {exercises.length}
                  {answered > 0 && (
                    <span className="ml-3">
                      正确 <span className="font-medium text-emerald-600">{correct}</span>
                    </span>
                  )}
                </div>
                <div className="flex gap-2">
                  <Button variant="ghost" size="sm" onClick={resetPractice} disabled={Object.keys(picked).length === 0}>
                    <RotateCcw className="mr-1 h-4 w-4" /> 重做本套
                  </Button>
                  <Button variant="outline" size="sm" onClick={() => void handleExport()}>
                    <Download className="mr-1 h-4 w-4" /> 导出
                  </Button>
                </div>
              </div>

              {exercises.length === 0 && (
                <div className="text-muted-foreground py-12 text-center text-sm">这套题暂时没有可用题目</div>
              )}

              <div className="flex flex-col gap-3">
                {exercises.map((exercise, index) => (
                  <QuestionCard
                    key={exercise.id}
                    exercise={exercise}
                    index={index}
                    pickedIndexes={picked[exercise.id] ?? []}
                    answered={Boolean(confirmed[exercise.id])}
                    onPick={handlePick}
                    onConfirm={() => setConfirmed((prev) => ({ ...prev, [exercise.id]: true }))}
                  />
                ))}
              </div>
            </>
          )}
        </>
      )}
    </div>
  );
}

function answerIndexes(exercise: ExerciseVO): number[] {
  if (exercise.type === "multi") return exercise.answerIndexes ?? [];
  return typeof exercise.answerIndex === "number" ? [exercise.answerIndex] : [];
}

function matchesAnswer(exercise: ExerciseVO, choices: number[]) {
  const answers = answerIndexes(exercise);
  return choices.length === answers.length && choices.every((index) => answers.includes(index));
}

function QuestionCard({
  exercise,
  index,
  pickedIndexes,
  answered,
  onPick,
  onConfirm
}: {
  exercise: ExerciseVO;
  index: number;
  pickedIndexes: number[];
  answered: boolean;
  onPick: (exercise: ExerciseVO, index: number) => void;
  onConfirm: () => void;
}) {
  const answers = answerIndexes(exercise);
  const multi = exercise.type === "multi";
  const available = answers.length >= (multi ? 2 : 1);
  const isCorrect = answered && matchesAnswer(exercise, pickedIndexes);

  return (
    <Card>
      <CardContent className="p-4">
        <div className="mb-2 flex items-center gap-2">
          <span className="text-muted-foreground text-xs font-medium">第 {index + 1} 题</span>
          <span className="bg-muted rounded px-1.5 py-0.5 text-xs">{exercise.typeName}</span>
          {answered && (
            <span
              className={cn(
                "flex items-center gap-1 text-xs font-medium",
                isCorrect ? "text-emerald-600" : "text-rose-600"
              )}
            >
              {isCorrect ? <CheckCircle2 className="h-3.5 w-3.5" /> : <XCircle className="h-3.5 w-3.5" />}
              {isCorrect ? "答对了" : "答错了"}
            </span>
          )}
        </div>

        <p className="text-sm leading-relaxed">{exercise.stem}</p>

        <div className="mt-3 flex flex-col gap-1.5">
          {exercise.options.map((option, optionIndex) => {
            const isPicked = pickedIndexes.includes(optionIndex);
            const isAnswer = answers.includes(optionIndex);
            const showAsCorrect = answered && isAnswer;
            const showAsWrong = answered && isPicked && !isAnswer;
            return (
              <button
                key={`${exercise.id}-${optionIndex}`}
                type="button"
                disabled={answered || !available}
                aria-pressed={isPicked}
                onClick={() => onPick(exercise, optionIndex)}
                className={cn(
                  "flex items-start gap-2 rounded-md border px-3 py-2 text-left text-sm transition-colors",
                  !answered && "hover:bg-muted/60 cursor-pointer",
                  !answered && isPicked && "border-primary bg-muted",
                  showAsCorrect && "border-emerald-300 bg-emerald-50 text-emerald-800",
                  showAsWrong && "border-rose-300 bg-rose-50 text-rose-800",
                  answered && !showAsCorrect && !showAsWrong && "opacity-60"
                )}
              >
                <span className="text-muted-foreground shrink-0">
                  {exercise.type === "judge" ? "·" : `${String.fromCharCode(65 + optionIndex)}.`}
                </span>
                <span>{option}</span>
              </button>
            );
          })}
        </div>

        {multi && !available && <p className="text-muted-foreground mt-3 text-xs">历史题目缺少完整参考答案</p>}
        {multi && available && !answered && (
          <Button className="mt-3" size="sm" onClick={onConfirm} disabled={!pickedIndexes.length}>
            提交本题
          </Button>
        )}
        {answered && exercise.explanation && (
          <div className="text-muted-foreground mt-3 border-l-2 pl-3 text-xs leading-relaxed">
            解析：{exercise.explanation}
          </div>
        )}
      </CardContent>
    </Card>
  );
}
