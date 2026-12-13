<template>
  <div>
    <div class="toolbar">
      <h2 class="panel-title">数据统计</h2>
      <span class="toolbar-count">统计时间 {{ formatDateTime(data.stats.generatedAt) }}</span>
    </div>

    <div class="stat-group">
      <div class="stat-group-title">用户</div>
      <div class="stat-grid">
        <div class="stat-card"><div class="stat-num">{{ data.stats.users.total }}</div><div class="stat-label">用户总数</div></div>
        <div class="stat-card"><div class="stat-num">{{ data.stats.users.teachers }}</div><div class="stat-label">认证教师</div></div>
        <div class="stat-card"><div class="stat-num">{{ data.stats.users.banned }}</div><div class="stat-label">已封禁</div></div>
      </div>
    </div>

    <div class="stat-group">
      <div class="stat-group-title">内容</div>
      <div class="stat-grid">
        <div class="stat-card"><div class="stat-num">{{ data.stats.materials.total }}</div><div class="stat-label">资料总数</div></div>
        <div class="stat-card"><div class="stat-num">{{ data.stats.materials.takenDown }}</div><div class="stat-label">已下架</div></div>
      </div>
    </div>

    <p class="stat-note">
      统计口径与用户端 admin 云函数的 stats 动作一致：仅统计用户与资料两类指标。
    </p>
  </div>
</template>

<script setup>
import { onMounted } from 'vue'
import { useDataStore } from '../../stores/data'
import { formatDateTime } from '../../utils/format'

const data = useDataStore()

onMounted(() => { data.loadStats() })
</script>

<style scoped>
/* 页面标题栏沿用 global.css 的 .toolbar / .panel-title / .toolbar-count */
.stat-group { margin-bottom: 26px; }
.stat-group-title {
  color: var(--cs-label-2); font-size: 13px; font-weight: 700;
  letter-spacing: 1.5px; margin-bottom: 14px; text-transform: uppercase;
}
.stat-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(160px, 1fr)); gap: 16px; }
.stat-card {
  display: flex; flex-direction: column; align-items: center; justify-content: center;
  padding: 26px 16px; border-radius: 14px; background: var(--cs-surface);
  border: 1px solid var(--cs-border-card);
  box-shadow: var(--cs-shadow-card);
  transition: all .2s cubic-bezier(.2, .8, .2, 1);
}
.stat-card:hover {
  transform: translateY(-3px);
  box-shadow: var(--cs-shadow-card-hover);
  border-color: var(--cs-brand-soft);
}
/* 大数字：宋体 + 墨绿，对齐用户端 ledger-value / total-number 的序号写法 */
.stat-num {
  color: var(--cs-brand-text); font-family: "Songti SC", "STSong", "SimSun", serif;
  font-size: 38px; font-weight: 700; line-height: 1.1;
  font-variant-numeric: tabular-nums;
}
.stat-label { margin-top: 10px; color: var(--cs-label-2); font-size: 13px; font-weight: 500; text-align: center; }
.stat-note { margin: 8px 0 0; color: var(--cs-label-2); font-size: 13px; line-height: 1.6; }
</style>
