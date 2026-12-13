import { api } from "./api";

export type StudyAction = "summarize" | "rewrite" | "exercise";
export type StudyTaskStatus = "PENDING" | "RUNNING" | "SUCCESS" | "FAILED";

export interface StudyTask {
  id: string;
  kbId?: string | null;
  title?: string | null;
  action: StudyAction;
  /** JSON 数组文本，需 parse */
  docIds: string;
  /** JSON 对象文本，需 parse */
  options?: string | null;
  status: StudyTaskStatus;
  totalSegments?: number | null;
  doneSegments?: number | null;
  result?: string | null;
  errorMsg?: string | null;
  model?: string | null;
  durationMs?: number | null;
  createdBy?: string | null;
  createTime?: string | null;
  updateTime?: string | null;
}

export interface StudyTaskOptions {
  questionCount?: number;
  questionTypes?: string[];
  difficulty?: string;
  requirement?: string;
}

export interface CreateStudyTaskPayload {
  docIds: string[];
  action: StudyAction;
  title?: string;
  questionCount?: number;
  questionTypes?: string[];
  difficulty?: string;
  requirement?: string;
}

export interface ExerciseItem {
  type: string;
  stem: string;
  options: string[];
  answer: string;
  answerIndex: number;
  answerIndexes?: number[];
  explanation: string;
}

export const createStudyTask = async (payload: CreateStudyTaskPayload): Promise<string> => {
  return api.post<string, string>("/study/tasks", payload);
};

export const getStudyTask = async (id: string): Promise<StudyTask> => {
  return api.get<StudyTask, StudyTask>(`/study/tasks/${id}`);
};

export const listStudyTasks = async (limit = 20): Promise<StudyTask[]> => {
  return api.get<StudyTask[], StudyTask[]>("/study/tasks", { params: { limit } });
};

export const retryStudyTask = async (id: string): Promise<void> => {
  await api.post(`/study/tasks/${id}/retry`);
};

/** docIds / options 在库里是文本，读出来要解一次 */
export function parseDocIds(task: StudyTask): string[] {
  try {
    const parsed = JSON.parse(task.docIds || "[]");
    return Array.isArray(parsed) ? parsed.map(String) : [];
  } catch {
    return [];
  }
}

export function parseOptions(task: StudyTask): StudyTaskOptions {
  try {
    return JSON.parse(task.options || "{}") as StudyTaskOptions;
  } catch {
    return {};
  }
}

export function parseExercises(result: string | null | undefined): ExerciseItem[] {
  if (!result) {
    return [];
  }
  try {
    const parsed = JSON.parse(result);
    if (!Array.isArray(parsed)) {
      return [];
    }
    return parsed
      .filter((item) => item && typeof item.stem === "string")
      .map((item) => ({
        type: String(item.type ?? "single"),
        stem: item.stem,
        options: Array.isArray(item.options) ? item.options.map(String) : [],
        answer: String(item.answer ?? ""),
        answerIndex: typeof item.answerIndex === "number" ? item.answerIndex : -1,
        answerIndexes: Array.isArray(item.answerIndexes) ? item.answerIndexes.filter(Number.isInteger) : [],
        explanation: String(item.explanation ?? "")
      }));
  } catch {
    return [];
  }
}

export const ACTION_LABELS: Record<StudyAction, string> = {
  summarize: "内容总结",
  rewrite: "生成资料",
  exercise: "练习题"
};

/* ------------------------------------------------------------------
 * 题库：出题产出的结构化结果（t_exercise_set / t_exercise）
 * 与上面的 StudyTask 区分开——任务是一次加工过程，套卷是它的可用产出
 * ------------------------------------------------------------------ */

export interface ExerciseSetItem {
  id: string;
  title?: string | null;
  questionCount?: number | null;
  /** 题型概览，如「单选 6 / 多选 2 / 判断 2」 */
  typeSummary?: string | null;
  model?: string | null;
  createTime?: string | null;
}

export interface ExerciseVO {
  id: string;
  seq: number;
  type: string;
  typeName: string;
  stem: string;
  options: string[];
  answer: string;
  answerIndex?: number | null;
  answerIndexes?: number[];
  explanation?: string | null;
  difficulty?: string | null;
  disabled: boolean;
}

export interface ExerciseSetDetail {
  id: string;
  title?: string | null;
  questionCount?: number | null;
  /** 出题参数 JSON 文本 */
  options?: string | null;
  model?: string | null;
  createTime?: string | null;
  exercises: ExerciseVO[];
}

export const listExerciseSets = async (limit = 20): Promise<ExerciseSetItem[]> => {
  return api.get<ExerciseSetItem[], ExerciseSetItem[]>("/study/sets", { params: { limit } });
};

export const getExerciseSet = async (setId: string): Promise<ExerciseSetDetail> => {
  return api.get<ExerciseSetDetail, ExerciseSetDetail>(`/study/sets/${setId}`);
};

export const markExerciseDisabled = async (exerciseId: string, value: boolean): Promise<void> => {
  await api.post(`/study/exercises/${exerciseId}/disabled`, null, { params: { value } });
};

export const deleteExercise = async (exerciseId: string): Promise<void> => {
  await api.delete(`/study/exercises/${exerciseId}`);
};

export const deleteExerciseSet = async (setId: string): Promise<void> => {
  await api.delete(`/study/sets/${setId}`);
};

/**
 * 导出 Markdown 并触发下载
 * <p>
 * 不能直接 window.open：接口要带 Authorization 头，走 axios 取 blob 再落盘。
 */
export const downloadExerciseSetMarkdown = async (setId: string, title?: string | null): Promise<void> => {
  const blob = await api.get<Blob, Blob>(`/study/sets/${setId}/export`, { responseType: "blob" });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = `${(title || "练习题").replace(/[\\/:*?"<>|\s]+/g, "_")}.md`;
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
};
