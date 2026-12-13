<template>
  <!--
    统一图标（单色线性，纯扁平）。
    设计约定：只用 currentColor 描边，不填充、无渐变无投影，
    颜色完全由外层容器的 color 决定（侧栏 = --cs-label-2 / 选中态 = --cs-on-brand，
    图标块 = --cs-brand-text），因此这里不出现任何写死色值。
    视觉规格：24 视窗、1.6 描边、圆角端点，与用户端图标块（.course-initial）同一克制程度。
  -->
  <svg
    class="cs-icon"
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    :stroke-width="strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    focusable="false"
    v-html="shapes"
  />
</template>

<script setup>
import { computed } from 'vue'

// 图标库：值是 24×24 视窗下的静态 SVG 片段。
// 内容全部写死在源码里（不含任何外部/用户输入），用 v-html 注入是安全的，
// 这样比给每个图标写一堆模板分支简洁得多。
const ICONS = {
  // 教师审批：认证通过
  check: '<circle cx="12" cy="12" r="8.5"/><path d="M8.4 12.2l2.5 2.5 4.7-5.2"/>',
  // 意见反馈：对话气泡（两条横线代表反馈文字）
  message: '<path d="M3.8 8A2.2 2.2 0 0 1 6 5.8h12A2.2 2.2 0 0 1 20.2 8v6.4A2.2 2.2 0 0 1 18 16.6h-6.6L7 20.2v-3.6H6A2.2 2.2 0 0 1 3.8 14.4z"/><path d="M8 9.6h8M8 12.4h5.2"/>',
  // 新建：加号
  plus: '<path d="M12 5.5v13M5.5 12h13"/>',
  // 资料治理：文档
  doc: '<path d="M13.5 3.5H7.5A1.5 1.5 0 0 0 6 5v14a1.5 1.5 0 0 0 1.5 1.5h9A1.5 1.5 0 0 0 18 19V8z"/><path d="M13.5 3.5V8H18"/><path d="M9 12.5h6M9 16h4"/>',
  // 举报处理：旗帜
  flag: '<path d="M6 21V4"/><path d="M6 5h11l-2 3.5 2 3.5H6"/>',
  // 用户管理：双人
  users: '<circle cx="10" cy="8.5" r="3.2"/><path d="M4.5 19.5v-1.2a4 4 0 0 1 4-4h3a4 4 0 0 1 4 4v1.2"/><path d="M16.2 5.6a3.2 3.2 0 0 1 0 5.8"/><path d="M17.5 14.6a4 4 0 0 1 2 3.5v1.4"/>',
  // 管理员账号：钥匙（水平朝向，小尺寸下最易辨认）
  key: '<circle cx="7.6" cy="12" r="4"/><path d="M11.6 12H20"/><path d="M17.2 12v3"/><path d="M20 12v2.2"/>',
  // 公告管理：喇叭。
  // 两道声波用二次贝塞尔（q）而不是圆弧：圆弧在 24 视窗里容易超出边界被裁掉
  // （早先用 a7 7 从 x=18.2 出发会鼓到 x≈25.2，直接看不见）。
  megaphone: '<path d="M4 10.5v3A1.5 1.5 0 0 0 5.5 15H8l4.5 3.5V6L8 9.5H5.5A1.5 1.5 0 0 0 4 10.5z"/><path d="M14.5 9.5q3 2.5 0 5"/><path d="M17 7.5q5 4.5 0 9"/>',
  // 语录设置：引号
  quote: '<path d="M6.8 17v-4.4a5 5 0 0 1 5-5"/><path d="M13.8 17v-4.4a5 5 0 0 1 5-5"/>',
  // 学院管理：楼宇
  building: '<path d="M3.5 9.2 12 4l8.5 5.2"/><path d="M6 9.5V18.2M10 9.5V18.2M14 9.5V18.2M18 9.5V18.2"/><path d="M3.8 18.4h16.4"/>',
  // 课程管理：翻开的书
  book: '<path d="M12 7.4C10.5 6.3 8.6 5.8 6.6 5.8c-1 0-2 .1-2.9.4v11.3c.9-.3 1.9-.4 2.9-.4 2 0 3.9.5 5.4 1.6"/><path d="M12 7.4c1.5-1.1 3.4-1.6 5.4-1.6 1 0 2 .1 2.9.4v11.3c-.9-.3-1.9-.4-2.9-.4-2 0-3.9.5-5.4 1.6"/><path d="M12 7.4v11.3"/>',
  // 数据统计：柱状
  chart: '<rect x="5.4" y="13" width="3.4" height="7" rx="1"/><rect x="10.3" y="9" width="3.4" height="11" rx="1"/><rect x="15.2" y="15.4" width="3.4" height="4.6" rx="1"/>'
}

const props = defineProps({
  name: { type: String, required: true },
  size: { type: [Number, String], default: 20 },
  strokeWidth: { type: [Number, String], default: 1.6 }
})

const shapes = computed(() => ICONS[props.name] || '')
</script>

<style scoped>
.cs-icon { display: block; flex-shrink: 0; }
</style>
