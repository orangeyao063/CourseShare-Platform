import { api } from "./api";

export interface UserModelConfig {
  provider: string;
  baseUrl: string;
  model: string;
  /** 形如 sk-ws-****abcd，只用于确认填对了，不提供明文 */
  apiKeyMasked?: string | null;
  verifyMsg?: string | null;
  verifyTime?: string | null;
}

export interface SaveUserModelPayload {
  provider: string;
  baseUrl: string;
  model: string;
  /** 留空表示只改模型、不动已存的 Key */
  apiKey?: string;
}

export interface VerifyResult {
  ok: boolean;
  message: string;
  latencyMs: number;
}

export const getMyModelConfig = async (): Promise<UserModelConfig | null> => {
  return api.get<UserModelConfig | null, UserModelConfig | null>("/user/model-config");
};

export const saveMyModelConfig = async (payload: SaveUserModelPayload): Promise<void> => {
  await api.put("/user/model-config", payload);
};

export const verifyMyModelConfig = async (payload: SaveUserModelPayload): Promise<VerifyResult> => {
  return api.post<VerifyResult, VerifyResult>("/user/model-config/verify", payload);
};

export const removeMyModelConfig = async (): Promise<void> => {
  await api.delete("/user/model-config");
};
