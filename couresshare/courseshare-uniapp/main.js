import { createSSRApp } from 'vue'
import App from './App.vue'
import './api/request'
// KaTeX 样式：AI 回答里的数学公式需要它才能正确排版
import 'katex/dist/katex.min.css'

export function createApp() {
  const app = createSSRApp(App)
  return { app }
}
