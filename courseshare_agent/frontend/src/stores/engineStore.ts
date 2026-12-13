import { create } from "zustand";

import { getSystemSettings } from "@/services/settingsService";

export type EngineType = "workflow" | "agent";

interface EngineState {
  engineType: EngineType | null;
  loading: boolean;
  /** 连续重试仍拿不到引擎类型时置位，由 EngineGate 展示重试入口 */
  unreachable: boolean;
  initialize: () => Promise<void>;
}

/** 三次尝试的间隔，前面的 0 表示立即发起；后端刚重启时第一发多半会拒连 */
const RETRY_DELAYS = [0, 500, 1500];

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

// 只允许在鉴权后的 EngineGate 内触发：未登录调 /rag/settings 会被拦截器重定向登录页
export const useEngineStore = create<EngineState>((set, get) => ({
  engineType: null,
  loading: false,
  unreachable: false,
  initialize: async () => {
    if (get().engineType || get().loading) return;
    set({ loading: true, unreachable: false });

    for (const delay of RETRY_DELAYS) {
      if (delay > 0) {
        await sleep(delay);
      }
      try {
        const settings = await getSystemSettings();
        const type = settings.engine?.type?.toLowerCase();
        set({ engineType: type === "agent" ? "agent" : "workflow", loading: false, unreachable: false });
        return;
      } catch (error) {
        console.warn("获取引擎类型失败，准备重试", error);
      }
    }

    // 不要把失败当成 workflow：那会让页面在不知情的情况下永久降级到另一套 UI
    set({ engineType: null, loading: false, unreachable: true });
  }
}));
