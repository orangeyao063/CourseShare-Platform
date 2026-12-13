<script setup>
import { onLaunch } from '@dcloudio/uni-app'
import { bootstrap } from '@/store/user'

onLaunch(() => {
  console.log('CourseShare 用户端启动')
  // 启动即恢复登录态：有 token 则拉取 /api/users/me，失败则清掉。
  bootstrap().catch((err) => {
    console.warn('[CourseShare] 启动初始化失败', err)
  })
})
</script>

<style>
/* 设计令牌 → 编辑部语义类 → 全局基础样式，顺序不可颠倒 */
@import './styles/tokens.css';
@import './styles/editorial.css';
@import './styles/global.css';
</style>
