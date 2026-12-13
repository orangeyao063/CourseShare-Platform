import * as React from "react";

import { Loading } from "@/components/common/Loading";
import { AgentChatPage } from "@/pages/AgentChatPage";
import { ChatPage } from "@/pages/ChatPage";
import { useEngineStore } from "@/stores/engineStore";

export function EngineGate() {
  const engineType = useEngineStore((state) => state.engineType);
  const loading = useEngineStore((state) => state.loading);
  const unreachable = useEngineStore((state) => state.unreachable);
  const initialize = useEngineStore((state) => state.initialize);

  React.useEffect(() => {
    initialize().catch(() => null);
  }, [initialize]);

  if (!engineType) {
    return (
      <div className="flex h-screen flex-col items-center justify-center gap-3 bg-white">
        {unreachable ? (
          <>
            <p className="text-sm text-muted-foreground">无法连接后端服务，未能确认当前执行引擎</p>
            <button
              type="button"
              onClick={() => initialize()}
              disabled={loading}
              className="rounded-md border px-3 py-1.5 text-xs transition-colors hover:bg-accent disabled:opacity-50"
            >
              {loading ? "重试中…" : "重试"}
            </button>
          </>
        ) : (
          <Loading />
        )}
      </div>
    );
  }

  return engineType === "agent" ? <AgentChatPage /> : <ChatPage />;
}
