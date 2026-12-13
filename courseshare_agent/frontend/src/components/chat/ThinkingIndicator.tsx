import { Brain, Loader2 } from "lucide-react";

interface ThinkingIndicatorProps {
  content?: string;
  duration?: number;
}

export function ThinkingIndicator({ content, duration }: ThinkingIndicatorProps) {
  return (
    <div className="rounded-xl border border-[#B9C8BE]/60 bg-[#E7ECE7]/60 p-4 shadow-sm">
      <div className="flex items-center gap-2 text-[#173F35]">
        <Loader2 className="h-4 w-4 animate-spin text-[#C8972E]" />
        <span className="text-sm font-semibold">正在深度思考...</span>
        {duration ? (
          <span className="rounded-full bg-[#173F35]/10 px-2.5 py-0.5 text-xs font-medium text-[#173F35]">
            {duration}秒
          </span>
        ) : null}
      </div>
      <div className="mt-3 flex items-start gap-2.5 text-sm text-[#445149]">
        <Brain className="mt-0.5 h-4 w-4 shrink-0 text-[#173F35]" />
        <p className="whitespace-pre-wrap leading-relaxed">
          {content || ""}
          <span className="ml-1 inline-block h-4 w-1.5 animate-pulse bg-[#C8972E] align-middle" />
        </p>
      </div>
    </div>
  );
}
