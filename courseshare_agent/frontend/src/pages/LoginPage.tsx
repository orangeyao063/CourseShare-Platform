import * as React from "react";
import { Eye, EyeOff, Lock, User } from "lucide-react";
import { useNavigate } from "react-router-dom";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Checkbox } from "@/components/ui/checkbox";
import { useAuthStore } from "@/stores/authStore";

export function LoginPage() {
  const navigate = useNavigate();
  const { login, isLoading } = useAuthStore();
  const [showPassword, setShowPassword] = React.useState(false);
  const [remember, setRemember] = React.useState(true);
  const [form, setForm] = React.useState({ username: "admin", password: "admin" });
  const [error, setError] = React.useState<string | null>(null);

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    setError(null);
    if (!form.username.trim() || !form.password.trim()) {
      setError("请输入用户名和密码。");
      return;
    }
    try {
      await login(form.username.trim(), form.password.trim());
      if (!remember) {
        // 如需仅在内存中保存登录态，可在此扩展。
      }
      navigate("/chat");
    } catch (err) {
      setError((err as Error).message || "登录失败，请稍后重试。");
    }
  };

  return (
    <div className="relative flex min-h-screen items-center justify-center overflow-hidden px-4">
      <div className="absolute inset-0 bg-gradient-to-br from-[#F5F0E6] via-[#EFE8DB] to-[#E7ECE7] dark:from-[#16211C] dark:via-[#1E2A24] dark:to-[#26332C]" />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -top-32 right-12 h-80 w-80 rounded-full bg-[#C8972E]/10 blur-3xl"
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -bottom-32 left-12 h-80 w-80 rounded-full bg-[#173F35]/10 blur-3xl"
      />
      <div className="relative z-10 w-full max-w-md rounded-3xl border border-[#CFC5B4]/60 bg-[#FFFAF0]/90 p-9 shadow-[0_24px_60px_-15px_rgba(23,63,53,0.16)] backdrop-blur-xl">
        <div className="mb-7 flex items-center gap-4">
          <div className="relative flex h-12 w-12 shrink-0 items-center justify-center rounded-2xl border border-[#CFC5B4]/70 bg-gradient-to-br from-[#FFFAF0] to-[#E9EEE7] text-2xl font-bold text-[#173F35] shadow-sm font-serif">
            课
            <span className="absolute right-2 top-2 h-2 w-2 rounded-full bg-[#C8972E] shadow-[0_0_6px_rgba(200,151,46,0.6)]" />
          </div>
          <div>
            <p className="font-display text-2xl font-bold tracking-tight text-[#173F35]">欢迎回来</p>
            <p className="mt-0.5 text-sm text-[#68746D]">
              登录后继续你的课程探索与智能问答
            </p>
          </div>
        </div>
        <form className="space-y-4" onSubmit={handleSubmit}>
          <div className="space-y-2">
            <label className="text-xs font-semibold uppercase tracking-wide text-[#68746D]">
              用户名
            </label>
            <div className="relative">
              <User className="absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-[#68746D]" />
              <Input
                placeholder="请输入用户名"
                value={form.username}
                onChange={(event) => setForm((prev) => ({ ...prev, username: event.target.value }))}
                className="h-11 rounded-xl border-[#CFC5B4]/70 bg-[#F5F0E6]/60 pl-10 focus-visible:border-[#173F35] focus-visible:bg-white focus-visible:ring-[#173F35]/15"
                autoComplete="username"
              />
            </div>
          </div>
          <div className="space-y-2">
            <label className="text-xs font-semibold uppercase tracking-wide text-[#68746D]">
              密码
            </label>
            <div className="relative">
              <Lock className="absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-[#68746D]" />
              <Input
                type={showPassword ? "text" : "password"}
                placeholder="请输入密码"
                value={form.password}
                onChange={(event) => setForm((prev) => ({ ...prev, password: event.target.value }))}
                className="h-11 rounded-xl border-[#CFC5B4]/70 bg-[#F5F0E6]/60 pl-10 pr-10 focus-visible:border-[#173F35] focus-visible:bg-white focus-visible:ring-[#173F35]/15"
                autoComplete="current-password"
              />
              <button
                type="button"
                onClick={() => setShowPassword((prev) => !prev)}
                className="absolute right-3.5 top-1/2 -translate-y-1/2 text-[#68746D] transition-colors hover:text-[#173F35]"
                aria-label="显示或隐藏密码"
              >
                {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
          </div>
          <div className="flex items-center justify-between pt-1 text-sm">
            <label className="flex cursor-pointer items-center gap-2 text-[#445149]">
              <Checkbox checked={remember} onCheckedChange={(value) => setRemember(Boolean(value))} />
              记住我
            </label>
            <span className="text-xs text-[#68746D]">账号由管理员初始化</span>
          </div>
          {error ? (
            <p className="rounded-xl border border-destructive/25 bg-destructive/10 px-3.5 py-2.5 text-center text-sm text-destructive">
              {error}
            </p>
          ) : null}
          <Button
            type="submit"
            className="mt-2 h-11 w-full rounded-xl bg-gradient-to-br from-[#173F35] to-[#1E4D41] text-base font-semibold text-[#FFFAF0] shadow-[0_6px_18px_-2px_rgba(23,63,53,0.28)] transition-all hover:opacity-95 active:scale-[0.99]"
            disabled={isLoading}
          >
            {isLoading ? "正在登录..." : "登录"}
          </Button>
        </form>
      </div>
    </div>
  );
}
