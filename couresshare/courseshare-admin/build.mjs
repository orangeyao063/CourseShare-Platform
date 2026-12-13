// 构建/托管脚本：用 esbuild 编译 Vue SFC（不依赖被拦截的 rollup 原生模块）。
// 同时用 esbuild 内置 serve 托管 dist，避免再引入 rollup/vite。
import esbuild from 'esbuild'
const { context } = esbuild
import { parse, compileScript, compileTemplate, compileStyle } from '@vue/compiler-sfc'
import path from 'node:path'
import fs from 'node:fs'
import crypto from 'node:crypto'

const root = process.cwd()
const outdir = path.join(root, 'dist')
const PORT = 5173

// 把绝对路径变成稳定的 8 位 scope id（scoped 样式与 template 必须一致）
function scopeId(file) {
  return crypto.createHash('md5').update(file).digest('hex').slice(0, 8)
}

function vuePlugin() {
  return {
    name: 'vue-sfc',
    setup(b) {
      b.onResolve({ filter: /\.vue$/ }, (args) => ({
        path: path.resolve(args.resolveDir, args.path),
        namespace: 'vue-sfc',
      }))

      b.onLoad({ filter: /.*/, namespace: 'vue-sfc' }, async (args) => {
        const source = await fs.promises.readFile(args.path, 'utf8')
        const { descriptor, errors } = parse(source, {
          filename: args.path,
          sourceMap: false,
        })
        if (errors && errors.length) {
          throw errors[0]
        }

        const id = scopeId(args.path)
        const isProd = process.env.NODE_ENV === 'production'
        const hasScoped = descriptor.styles.some((s) => s.scoped)

        // 1) script（支持 <script setup> 与 <script>）
        const scriptResult = compileScript(descriptor, { id, isProd })
        let scriptCode = scriptResult.content
        if (!/export\s+default/.test(scriptCode)) {
          scriptCode = 'export default {}'
        }
        // 把 export default 改为本地变量，方便合并 render
        scriptCode = scriptCode.replace(/export\s+default\s+/, 'const __sfc__ = ')

        // 2) template
        // 这里刻意传 scoped: false，改为在下方挂 __scopeId 走「运行时注入」，
        // 理由有两个：
        //   a) hoistStatic 会把 scopeId 属性从提升出去的 props 里丢掉，
        //      于是像 <div class="login-page"> 这种元素拿不到 data-v-xxx，
        //      而样式选择器又是 .login-page[data-v-xxx]，直接失配（整页无样式）；
        //   b) 关掉静态提升后，不再生成 createStaticVNode（它用 innerHTML 建节点，
        //      运行时 scopeId 补不进内部元素）。
        // 这也是 @vitejs/plugin-vue 的标准做法。
        let templateCode = ''
        if (descriptor.template) {
          const tpl = compileTemplate({
            source: descriptor.template.content,
            filename: args.path,
            id,
            scoped: false,
            compilerOptions: {
              bindingMetadata: scriptResult.bindings,
              hoistStatic: false,
            },
          })
          if (tpl.errors && tpl.errors.length) throw tpl.errors[0]
          templateCode = tpl.code
            .replace(/export\s+default\s+/, '')
            .replace(/export\s+function\s+render/, 'function render')
        }

        // 3) styles（scoped 与非 scoped 都编译，运行时注入）
        const css = descriptor.styles
          .map((style) =>
            compileStyle({
              source: style.content,
              filename: args.path,
              id,
              scoped: style.scoped,
            }).code
          )
          .join('\n')

        let code = scriptCode + '\n' + templateCode + '\n'
        if (descriptor.template) {
          code += '__sfc__.render = render;\n'
        }
        // scoped 样式的选择器是 .foo[data-v-xxxx]，属性由运行时按 __scopeId 注入
        if (hasScoped) {
          code += `__sfc__.__scopeId = ${JSON.stringify(`data-v-${id}`)};\n`
        }
        if (css.trim()) {
          code +=
            `if (typeof document !== 'undefined') {\n` +
            `  const __style = document.createElement('style');\n` +
            `  __style.textContent = ${JSON.stringify(css)};\n` +
            `  document.head.appendChild(__style);\n` +
            `}\n`
        }
        code += 'export default __sfc__;\n'

        return {
          contents: code,
          loader: 'js',
          resolveDir: path.dirname(args.path),
        }
      })
    },
  }
}

// 生成 dist/index.html（esbuild serve 会把它作为入口页）
// 注意：esbuild 只把 JS 里 import 的 CSS 抽取成 dist/app.css，并不会自动注入，
// 必须在 <head> 里显式 link，否则页面是无样式的。
function writeIndexHtml() {
  fs.mkdirSync(outdir, { recursive: true })
  fs.writeFileSync(
    path.join(outdir, 'index.html'),
    `<!DOCTYPE html>
<html lang="zh-CN">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>CourseShare · 管理端</title>
    <link rel="stylesheet" href="./app.css" />
  </head>
  <body>
    <div id="app"></div>
    <script type="module" src="./app.js"></script>
  </body>
</html>
`
  )
}

const isProd = process.env.NODE_ENV === 'production'
writeIndexHtml()

const ctx = await context({
  entryPoints: [path.join(root, 'src/main.js')],
  // 用 outdir + splitting：axios 等依赖一并打进 chunks；管理端统一走 axios → Spring Boot 后端，
  // 后端不可达时由 services/adminService 自动回退本地 mock（src/mock/cloudMock.js）。
  outdir,
  entryNames: 'app',
  chunkNames: 'chunks/[name]-[hash]',
  splitting: true,
  bundle: true,
  format: 'esm',
  platform: 'browser',
  target: ['es2020'],
  logLevel: 'info',
  sourcemap: false,
  define: {
    __DEV__: isProd ? 'false' : 'true',
    // esbuild 不处理 import.meta.env（那是 Vite 的注入），不替换的话
    // 浏览器原生 ESM 里 import.meta.env 是 undefined，读 .VITE_API_BASE 会直接抛错白屏。
    // 定义成空对象 → config/index.js 的 `import.meta.env.VITE_API_BASE || '/api'` 回落到 /api。
    'import.meta.env': '{}',
    __VUE_OPTIONS_API__: 'true',
    __VUE_PROD_DEVTOOLS__: 'false',
    __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'false',
    'process.env.NODE_ENV': JSON.stringify(isProd ? 'production' : 'development'),
  },
  plugins: [vuePlugin()],
})

// BUILD_ONLY=1 时只产出 dist（一次性构建，给部署用）；否则构建后常驻 serve（开发预览）。
if (process.env.BUILD_ONLY === '1') {
  await ctx.rebuild()
  await ctx.dispose()
  console.log('[esbuild] build finished -> dist')
} else {
  const { host, port } = await ctx.serve({ servedir: outdir, port: PORT })
  console.log(`[esbuild] serving on http://${host}:${port}`)
  // 保持进程存活
  process.stdin.resume()
}
