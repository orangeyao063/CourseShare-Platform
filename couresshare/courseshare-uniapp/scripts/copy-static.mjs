// 构建后置步骤：把根目录 static/ 原样复制到 H5 产物目录。
// 背景：本项目是扁平结构（manifest.json / static 都在根目录），
// uni build 在 UNI_INPUT_DIR=. 时不会自动搬运根 static 到 dist/build/h5，
// 导致 tabBar 图标（static/tabbar/*.png）在 H5 下 404。
import { cpSync, existsSync, rmSync } from 'node:fs'
import { resolve } from 'node:path'

const src = resolve(process.cwd(), 'static')
const dest = resolve(process.cwd(), 'dist/build/h5/static')

if (!existsSync(src)) {
  console.log('[build:h5] 未找到 static/，跳过复制')
  process.exit(0)
}

if (existsSync(dest)) rmSync(dest, { recursive: true, force: true })
cpSync(src, dest, { recursive: true })
console.log('[build:h5] static/ 已复制到', dest)
