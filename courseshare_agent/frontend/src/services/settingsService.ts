import { api } from "@/services/api";

export interface SystemSettings {
  engine: {
    type: string;
  };
  backends: {
    storage: {
      type: string;
      kbBucket: string;
      assetBucket: string;
      endpoint?: string | null;
      publicUrl?: string | null;
      region?: string | null;
    };
    vector: {
      type: string;
    };
    keyword: {
      type: string;
      uris?: string | null;
      index?: string | null;
      analyzer?: string | null;
      searchAnalyzer?: string | null;
    };
    graph: {
      type: string;
      baseUrl?: string | null;
      queryMode?: string | null;
      embeddingModel?: string | null;
    };
  };
  rag: {
    default: {
      collectionName: string;
      dimension: number;
      metricType: string;
      sseTimeoutMs: number;
    };
    features: {
      queryRewrite: boolean;
      rerank: boolean;
      citation: boolean;
      contextEnrich: boolean;
      trace: boolean;
    };
    search: {
      defaultTopK: number;
      recallBudget: number;
      scope: {
        minIntentScore: number;
        confidenceThreshold: number;
        supplementRatio: number;
      };
      channels: {
        timeoutMs: number;
        vector: RetrievalChannel;
        keyword: RetrievalChannel;
        graph: RetrievalChannel;
        webSearch: RetrievalChannel & {
          count: number;
          timeoutSeconds: number;
          apiKeyConfigured: boolean;
        };
      };
      fusion: {
        strategy: string;
        rrfK: number;
        rerankCandidateLimit: number;
      };
    };
    rateLimit: {
      global: {
        enabled: boolean;
        maxConcurrent: number;
        maxWaitSeconds: number;
        leaseSeconds: number;
        pollIntervalMs: number;
      };
    };
    memory: {
      historyKeepTurns: number;
      summaryStartTurns: number;
      summaryEnabled: boolean;
      summaryMaxChars: number;
      titleMaxLength: number;
    };
  };
  ai: {
    providers: Record<
      string,
      {
        url: string;
        apiKey?: string | null;
        endpoints: Record<string, string>;
      }
    >;
    selection: {
      failureThreshold: number;
      openDurationMs: number;
    };
    stream: {
      messageChunkSize: number;
    };
    chat: ModelGroup;
    embedding: ModelGroup;
    rerank: ModelGroup;
    vlm?: ModelGroup | null;
  };
  upload: {
    maxFileSize: number;
    maxRequestSize: number;
  };
}

export interface RetrievalChannel {
  enabled: boolean;
  weight: number;
}

export interface ModelGroup {
  defaultModel?: string | null;
  candidates: ModelCandidate[];
  // chat 组档位机制字段，embedding/rerank/vlm 为空
  defaultTier?: string | null;
  deepThinkingTier?: string | null;
  tiers?: Record<string, TierConfig> | null;
}

export interface TierConfig {
  candidates: string[];
  timeoutMs?: number | null;
}

export interface ModelCandidate {
  id: string;
  provider: string;
  model: string;
  url?: string | null;
  dimension?: number | null;
  priority?: number | null;
  enabled?: boolean | null;
  supportsThinking?: boolean | null;
}

export async function getSystemSettings(): Promise<SystemSettings> {
  return api.get<SystemSettings, SystemSettings>("/rag/settings");
}

// ==================== 模型配置热加载与连通性探测 ====================

export interface ModelConfigInfo {
  version: number;
  overridePath: string;
}

export interface ModelConfigReloadResult {
  version: number;
  reloadedAt: string;
  overridePath: string;
  overrideFileFound: boolean;
  providerCount: number;
  chatModelCount: number;
  tiers: string[];
  addedProviders: string[];
  removedProviders: string[];
  addedChatModels: string[];
  removedChatModels: string[];
  apiKeyChangedProviders: string[];
  durationMs: number;
}

export interface ProviderProbeResult {
  ok: boolean;
  provider: string;
  model: string | null;
  /** 探测方式：models（查模型列表，毫秒级）/ chat（最小对话，较慢） */
  mode: "models" | "chat" | null;
  latencyMs: number;
  /** 成功时是结论，失败时是原因 */
  reply: string;
  /** 端点通但模型名不在列表里，需要人工确认 */
  partial: boolean;
  endpoint: string | null;
}

export async function getModelConfigInfo(): Promise<ModelConfigInfo> {
  return api.get<ModelConfigInfo, ModelConfigInfo>("/admin/model-config");
}

export async function reloadModelConfig(): Promise<ModelConfigReloadResult> {
  return api.post<ModelConfigReloadResult, ModelConfigReloadResult>("/admin/model-config/reload");
}

export async function probeProvider(provider: string, model?: string): Promise<ProviderProbeResult> {
  return api.post<ProviderProbeResult, ProviderProbeResult>("/admin/model-config/probe", { provider, model });
}
