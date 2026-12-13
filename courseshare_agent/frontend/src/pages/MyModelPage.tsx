import { useCallback, useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { ArrowLeft, CheckCircle2, Cpu, Loader2, Save, Trash2, XCircle, Zap } from "lucide-react";
import { toast } from "sonner";

import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { cn } from "@/lib/utils";
import { getErrorMessage } from "@/utils/error";
import {
  getMyModelConfig,
  removeMyModelConfig,
  saveMyModelConfig,
  verifyMyModelConfig,
  type UserModelConfig
} from "@/services/userModelService";

/** 供应商预设：只预填地址，Key 和模型名仍要用户自己填 */
const PROVIDERS = [
  {
    key: "bailian",
    label: "阿里云百炼",
    baseUrl: "https://dashscope.aliyuncs.com/compatible-mode/v1",
    modelHint: "qwen-plus",
    doc: "控制台 → API-KEY 管理"
  },
  {
    key: "deepseek",
    label: "DeepSeek",
    baseUrl: "https://api.deepseek.com/v1",
    modelHint: "deepseek-chat",
    doc: "platform.deepseek.com → API keys"
  },
  {
    key: "ollama",
    label: "本地 Ollama",
    baseUrl: "http://127.0.0.1:11434/v1",
    modelHint: "qwen3:8b",
    doc: "本地服务，Key 随便填"
  },
  {
    key: "custom",
    label: "其他 OpenAI 兼容",
    baseUrl: "",
    modelHint: "自定义模型名",
    doc: "任何兼容 /chat/completions 的服务"
  }
];

/**
 * 我的模型：用户自带 API Key
 * <p>
 * 设计上刻意不做"查看明文"——有这条口子，一个 XSS 就等于把用户的账单交出去。
 * 改模型时 Key 留空即沿用已存的，不用反复粘。
 */
export function MyModelPage() {
  const navigate = useNavigate();
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [verifying, setVerifying] = useState(false);
  const [current, setCurrent] = useState<UserModelConfig | null>(null);

  const [provider, setProvider] = useState("bailian");
  const [baseUrl, setBaseUrl] = useState(PROVIDERS[0].baseUrl);
  const [model, setModel] = useState("");
  const [apiKey, setApiKey] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const config = await getMyModelConfig();
      setCurrent(config);
      if (config) {
        setProvider(config.provider);
        setBaseUrl(config.baseUrl);
        setModel(config.model);
      }
    } catch (error) {
      toast.error(getErrorMessage(error, "读取配置失败"));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const selected = useMemo(
    () => PROVIDERS.find((item) => item.key === provider) ?? PROVIDERS[0],
    [provider]
  );

  const handleProviderChange = (key: string) => {
    setProvider(key);
    const preset = PROVIDERS.find((item) => item.key === key);
    if (preset) {
      setBaseUrl(preset.baseUrl);
    }
  };

  const payload = { provider, baseUrl, model, apiKey: apiKey.trim() || undefined };

  const handleVerify = async () => {
    if (!baseUrl.trim() || !model.trim()) {
      toast.error("请先填写 Base URL 和模型名");
      return;
    }
    setVerifying(true);
    try {
      const result = await verifyMyModelConfig({ ...payload, apiKey: apiKey.trim() });
      if (result.ok) {
        toast.success(`${result.message}（${result.latencyMs}ms）`);
      } else {
        toast.error(result.message);
      }
    } catch (error) {
      toast.error(getErrorMessage(error, "测试失败"));
    } finally {
      setVerifying(false);
    }
  };

  const handleSave = async () => {
    if (!baseUrl.trim() || !model.trim()) {
      toast.error("请先填写 Base URL 和模型名");
      return;
    }
    if (!current && !apiKey.trim()) {
      toast.error("首次配置需要填写 API Key");
      return;
    }
    setSaving(true);
    try {
      await saveMyModelConfig(payload);
      setApiKey("");
      toast.success("已保存");
      await load();
    } catch (error) {
      toast.error(getErrorMessage(error, "保存失败"));
    } finally {
      setSaving(false);
    }
  };

  const handleRemove = async () => {
    if (!window.confirm("删除后会回到平台默认模型，确定吗？")) {
      return;
    }
    try {
      await removeMyModelConfig();
      setCurrent(null);
      setModel("");
      setApiKey("");
      toast.success("已删除，回到平台默认模型");
    } catch (error) {
      toast.error(getErrorMessage(error, "删除失败"));
    }
  };

  return (
    <div className="mx-auto flex h-full w-full max-w-2xl flex-col gap-4 overflow-y-auto p-6">
      <div className="flex items-center justify-between">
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
            <Cpu className="h-5 w-5" /> 我的模型
          </h1>
          <p className="text-muted-foreground mt-1 text-sm">
            用你自己的 API Key 和模型，不占用平台额度。留空则使用平台默认模型。
          </p>
        </div>
      </div>

      {loading ? (
        <div className="text-muted-foreground flex items-center justify-center py-16 text-sm">
          <Loader2 className="mr-2 h-4 w-4 animate-spin" /> 读取配置
        </div>
      ) : (
        <>
          {current && (
            <div className="flex items-center gap-2 rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-800">
              <CheckCircle2 className="h-4 w-4 shrink-0" />
              <span className="min-w-0 flex-1 truncate">
                正在使用 <strong>{current.model}</strong>（{current.provider}） · Key {current.apiKeyMasked}
              </span>
              <Button variant="ghost" size="sm" onClick={() => void handleRemove()}>
                <Trash2 className="h-4 w-4" />
              </Button>
            </div>
          )}

          <Card>
            <CardContent className="flex flex-col gap-4 p-4">
              <div>
                <Label className="mb-2 block text-sm">供应商</Label>
                <div className="flex flex-wrap gap-2">
                  {PROVIDERS.map((item) => (
                    <button
                      key={item.key}
                      type="button"
                      onClick={() => handleProviderChange(item.key)}
                      className={cn(
                        "rounded-full border px-3 py-1.5 text-sm transition-colors",
                        provider === item.key
                          ? "border-primary bg-primary text-primary-foreground"
                          : "hover:bg-muted"
                      )}
                    >
                      {item.label}
                    </button>
                  ))}
                </div>
                <p className="text-muted-foreground mt-1.5 text-xs">Key 获取：{selected.doc}</p>
              </div>

              <div>
                <Label htmlFor="baseUrl" className="mb-1.5 block text-sm">
                  Base URL
                </Label>
                <Input
                  id="baseUrl"
                  value={baseUrl}
                  onChange={(event) => setBaseUrl(event.target.value)}
                  placeholder="https://.../compatible-mode/v1"
                />
              </div>

              <div>
                <Label htmlFor="model" className="mb-1.5 block text-sm">
                  模型名
                </Label>
                <Input
                  id="model"
                  value={model}
                  onChange={(event) => setModel(event.target.value)}
                  placeholder={selected.modelHint}
                />
              </div>

              <div>
                <Label htmlFor="apiKey" className="mb-1.5 block text-sm">
                  API Key
                </Label>
                <Input
                  id="apiKey"
                  type="password"
                  value={apiKey}
                  onChange={(event) => setApiKey(event.target.value)}
                  placeholder={current ? "留空表示不修改已保存的 Key" : "粘贴你的 API Key"}
                  autoComplete="off"
                />
                <p className="text-muted-foreground mt-1.5 text-xs">
                  加密存储，保存后只能看到掩码；任何页面都不会显示明文。
                </p>
              </div>

              <div className="flex flex-wrap gap-2 pt-1">
                <Button variant="outline" onClick={() => void handleVerify()} disabled={verifying || saving}>
                  {verifying ? (
                    <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                  ) : (
                    <Zap className="mr-2 h-4 w-4" />
                  )}
                  测试连通
                </Button>
                <Button onClick={() => void handleSave()} disabled={saving || verifying}>
                  {saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <Save className="mr-2 h-4 w-4" />}
                  保存
                </Button>
              </div>

              {current?.verifyMsg && (
                <p className="text-muted-foreground flex items-center gap-1.5 text-xs">
                  <XCircle className="h-3.5 w-3.5" />
                  上次测试：{current.verifyMsg}
                </p>
              )}
            </CardContent>
          </Card>

          <p className="text-muted-foreground text-xs">
            提示：配置会加密保存，请先点「测试连通」确认能用。
            <br />
            当前版本仅完成配置与连通测试，<strong>对话尚未切换到你自己的模型</strong>（下一步接运行时）。
          </p>
        </>
      )}
    </div>
  );
}
