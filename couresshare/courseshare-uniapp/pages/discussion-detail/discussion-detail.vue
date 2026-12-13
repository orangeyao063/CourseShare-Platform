<template>
  <view class="detail-page">
    <cs-nav title="讨论" />

    <view v-if="loading" class="detail-loading">
      <view class="skeleton note-skeleton-line"></view>
      <view class="skeleton note-skeleton-line"></view>
    </view>

    <view v-else-if="errorMessage" class="not-found">
      <view class="not-found-mark">!</view>
      <view class="not-found-title">找不到这个帖子</view>
      <view class="not-found-description">{{ errorMessage }}</view>
    </view>

    <block v-else-if="post">
      <view class="post-header cs-paper">
        <view class="post-header-top">
          <view class="post-tag" :class="'discussion-tag-' + post.tag">
            {{ post.tag === 'course-content' ? '课程内容' : post.tag === 'exam-prep' ? '考试备考' : '学习资源' }}
          </view>
          <view class="post-reply-count">{{ post.replyCount }} 条回复</view>
        </view>
        <view class="post-title">{{ post.title }}</view>
        <view class="post-meta">{{ post.authorName }} · {{ post.timeLabel }}</view>
        <view class="post-body">{{ post.body }}</view>
      </view>

      <view class="replies-section cs-paper">
        <view class="replies-header">回复 ({{ post.replyCount }})</view>

        <view v-if="!replyTree.length" class="replies-empty">
          还没有回复，写下第一条回复吧
        </view>

        <view v-else class="replies-list">
          <view
            v-for="item in replyTree"
            :key="item._id"
            class="reply-item"
            :class="{ 'reply-mine': item.authorId === currentUserId }"
            @longpress="handleReplyLongPress"
            :data-reply-id="item._id"
            :data-author-id="item.authorId"
          >
            <view class="reply-author">{{ item.authorName }}</view>
            <view class="reply-time">{{ item.timeLabel }}</view>
            <view class="reply-body">{{ item.body }}</view>
            <view class="reply-actions">
              <text class="reply-action" @tap.stop="focusReplyInput(item._id, item.authorName)">回复</text>
            </view>

            <view
              v-for="childReply in item.childReplies"
              :key="childReply._id"
              class="reply-item reply-child"
              :class="{ 'reply-mine': childReply.authorId === currentUserId }"
              @longpress="handleReplyLongPress"
              :data-reply-id="childReply._id"
              :data-author-id="childReply.authorId"
            >
              <view class="reply-author">{{ childReply.authorName }}
                <text v-if="childReply.parentAuthorName" class="reply-to"> 回复 @{{ childReply.parentAuthorName }}</text>
              </view>
              <view class="reply-time">{{ childReply.timeLabel }}</view>
              <view class="reply-body">{{ childReply.body }}</view>
              <view class="reply-actions">
                <text class="reply-action" @tap.stop="focusReplyInput(childReply._id, childReply.authorName)">回复</text>
              </view>
            </view>
          </view>
        </view>
      </view>
    </block>

    <view class="reply-bar">
      <input
        class="reply-input cs-field"
        :placeholder="replyPlaceholder"
        v-model="replyBody"
        maxlength="500"
        :focus="replyFocused"
        @confirm="submitReply"
      />
      <button class="reply-send cs-action-primary" :disabled="!replyBody" @tap="submitReply">发送</button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref, nextTick } from 'vue'
import { onLoad, onPullDownRefresh } from '@dcloudio/uni-app'
import { getDiscussion, listReplies, createReply } from '@/api'
import { useUser, whenReady } from '@/store/user'

interface Reply {
  _id: string
  authorId?: string
  authorName?: string
  body: string
  createdAt?: string
  parentReplyId?: string
  parentAuthorName?: string
  childReplies?: Reply[]
  timeLabel?: string
}

interface Post {
  _id: string
  title?: string
  body?: string
  tag?: string
  authorName?: string
  replyCount?: number
  createdAt?: string
  timeLabel?: string
}

const userState = useUser()

const loading = ref(true)
const errorMessage = ref('')
const post = ref<Post | null>(null)
const replyTree = ref<Reply[]>([])
const replyBody = ref('')
const replyPlaceholder = ref('写下你的回复...')
const replyFocused = ref(false)
const replyParentId = ref<string | null>(null)
const currentUserId = ref('')
const replySubmitting = ref(false)

let pageAlive = false
let postId = ''

onLoad((options: any = {}) => {
  pageAlive = true
  postId = String(options.postId || '')
  loadDetail()
})

onPullDownRefresh(async () => {
  await loadDetail()
  uni.stopPullDownRefresh()
})

function buildReplyTree(replies: Reply[]): Reply[] {
  if (!Array.isArray(replies)) return []
  const topLevel: Reply[] = []
  const childMap = new Map<string, Reply[]>()
  for (const reply of replies) {
    if (reply.parentReplyId) {
      const parentId = String(reply.parentReplyId)
      const children = childMap.get(parentId) || []
      children.push(reply)
      childMap.set(parentId, children)
    } else {
      topLevel.push(reply)
    }
  }
  function attachChildren(reply: Reply): Reply[] {
    const children = childMap.get(reply._id) || []
    return children.map((child) => ({
      ...child,
      parentAuthorName: reply.authorName,
      childReplies: attachChildren(child)
    }))
  }
  return topLevel.map((r) => ({ ...r, childReplies: attachChildren(r) }))
}

function formatTime(isoString?: string): string {
  if (!isoString) return ''
  const date = new Date(isoString)
  if (Number.isNaN(date.getTime())) return ''
  const now = Date.now()
  const diff = now - date.getTime()
  const minutes = Math.floor(diff / 60000)
  if (minutes < 1) return '刚刚'
  if (minutes < 60) return `${minutes} 分钟前`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours} 小时前`
  const days = Math.floor(hours / 24)
  if (days < 30) return `${days} 天前`
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}/${pad(date.getMonth() + 1)}/${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function decoratePost(p: Post): Post {
  return {
    ...p,
    timeLabel: formatTime(p.createdAt)
  }
}
function decorateReply(r: Reply): Reply {
  return {
    ...r,
    timeLabel: formatTime(r.createdAt),
    childReplies: (r.childReplies || []).map(decorateReply)
  }
}

async function loadDetail(): Promise<void> {
  if (!pageAlive) return
  loading.value = true
  errorMessage.value = ''
  await whenReady()
  if (!pageAlive) return
  if (!userState.user) {
    uni.reLaunch({ url: '/pages/welcome/welcome' })
    return
  }
  currentUserId.value = (userState.user as { openid?: string } | null)?.openid || ''

  let p: Post | null = null
  try {
    p = (await getDiscussion(postId)) as Post | null
  } catch (e) {
    p = null
  }
  if (!pageAlive) return
  if (!p) {
    loading.value = false
    errorMessage.value = '帖子已被删除或不存在'
    return
  }

  let rawReplies: Reply[] = []
  try {
    rawReplies = (await listReplies(postId)) as Reply[]
  } catch (e) {
    rawReplies = []
  }
  if (!pageAlive) return
  const tree = buildReplyTree(Array.isArray(rawReplies) ? rawReplies : []).map(decorateReply)

  loading.value = false
  post.value = decoratePost({
    ...p,
    _id: postId,
    replyCount: Number(p.replyCount) || tree.length
  })
  replyTree.value = tree
}

function focusReplyInput(replyId: string, authorName?: string): void {
  replyFocused.value = false
  nextTick(() => {
    if (!pageAlive) return
    replyFocused.value = true
    replyParentId.value = replyId || null
    replyPlaceholder.value = authorName ? `回复 @${authorName}` : '写下你的回复...'
    replyBody.value = ''
  })
}

async function submitReply(): Promise<void> {
  if (replySubmitting.value) return
  const body = (replyBody.value || '').trim()
  if (!body) return
  if (!userState.user) {
    uni.showToast({ title: '请先登录', icon: 'none' })
    return
  }
  replySubmitting.value = true
  try {
    await createReply({ postId, body, parentReplyId: replyParentId.value })
    if (!pageAlive) return
    replyBody.value = ''
    replyFocused.value = false
    replyParentId.value = null
    replyPlaceholder.value = '写下你的回复...'
    uni.showToast({ title: '回复成功', icon: 'success' })
    await loadDetail()
  } catch (err) {
    uni.showToast({ title: err instanceof Error && err.message ? err.message : '回复失败', icon: 'none' })
  } finally {
    if (pageAlive) replySubmitting.value = false
  }
}

function handleReplyLongPress(e: any): void {
  if (!pageAlive) return
  const replyId = e.currentTarget.dataset.replyId as string | undefined
  const authorId = e.currentTarget.dataset.authorId as string | undefined
  const me = (userState.user as { openid?: string } | null)?.openid
  if (!me || me !== authorId) return
  uni.showActionSheet({
    itemList: ['删除'],
    itemColor: '#d84b5b',
    success: ({ tapIndex }) => {
      if (!pageAlive) return
      if (tapIndex === 0 && replyId) confirmDeleteReply(replyId)
    }
  })
}

function confirmDeleteReply(replyId: string): void {
  if (!pageAlive) return
  uni.showModal({
    title: '删除回复',
    content: '确认删除这条回复吗？',
    confirmColor: '#d84b5b',
    success: async (result) => {
      if (!pageAlive || !result.confirm) return
      // 后端暂无 replies 删除接口，网页版做本地移除：乐观删掉这条回复并重绘树。
      removeReplyLocally(replyId)
      if (post.value) {
        post.value = { ...post.value, replyCount: Math.max(0, (post.value.replyCount || 1) - 1) }
      }
      uni.showToast({ title: '已删除', icon: 'success' })
    }
  })
}

function removeReplyLocally(replyId: string): void {
  const walk = (list: Reply[]): Reply[] =>
    list
      .filter((r) => r._id !== replyId)
      .map((r) => ({ ...r, childReplies: walk(r.childReplies || []) }))
  replyTree.value = walk(replyTree.value)
}
</script>

<style scoped>
.detail-page { min-height: 100vh; padding-bottom: 150rpx; background: var(--cs-page-bg); color: var(--cs-label); }
.detail-loading, .not-found { padding-top: 48rpx; text-align: center; }
.note-skeleton-line { height: 100rpx; margin-bottom: 16rpx; border-radius: 20rpx; }
.not-found-mark { color: var(--cs-accent); font-size: 72rpx; }
.not-found-title { color: var(--cs-label); font-size: 34rpx; font-weight: 600; line-height: 1.4; }
.not-found-description { margin-top: 14rpx; color: var(--cs-label-2); font-size: 24rpx; }

.post-header { padding: 30rpx; }
.post-header-top { display: flex; align-items: center; justify-content: space-between; color: var(--cs-label-2); font-size: 22rpx; }
.post-tag { color: var(--cs-accent-text); font-weight: 600; }
.post-reply-count { color: var(--cs-label-2); font-size: 22rpx; }
.post-title { margin-top: 18rpx; color: var(--cs-label); font-size: 36rpx; font-weight: 600; line-height: 1.42; }
.post-meta { margin-top: 10rpx; color: var(--cs-label-2); font-size: 22rpx; }
.post-body { margin-top: 24rpx; color: var(--cs-label); font-size: 28rpx; line-height: 1.75; white-space: pre-wrap; }

.replies-section { margin-top: 24rpx; overflow: hidden; }
.replies-header { padding: 24rpx 28rpx; border-bottom: 1rpx solid var(--cs-border); color: var(--cs-brand-text); font: 700 30rpx/1.3 "Songti SC", "STSong", serif; }
.replies-empty { padding: 48rpx 24rpx; color: var(--cs-label-2); font-size: 24rpx; text-align: center; }

.reply-item { padding: 24rpx 28rpx; border-bottom: 1rpx solid var(--cs-border); }
.reply-item:last-child { border-bottom: 0; }
.reply-child { margin: 16rpx 0 0 34rpx; padding: 20rpx; border-left: 6rpx solid var(--cs-accent); border-radius: 16rpx; background: var(--cs-fill); }
.reply-mine { border-left: 6rpx solid var(--cs-brand-soft); }
.reply-author { color: var(--cs-label); font-size: 26rpx; font-weight: 600; }
.reply-to, .reply-time { color: var(--cs-label-2); font-size: 22rpx; }
.reply-body { margin-top: 10rpx; font-size: 26rpx; line-height: 1.6; white-space: pre-wrap; }
.reply-actions { margin-top: 10rpx; text-align: right; }
.reply-action { display: inline-flex; min-height: 60rpx; align-items: center; color: var(--cs-brand-text); font-size: 24rpx; }

.reply-bar { position: fixed; right: 0; bottom: 0; left: 0; z-index: 20; display: flex; padding: 16rpx 24rpx calc(16rpx + env(safe-area-inset-bottom)); gap: 12rpx; border-top: 1rpx solid var(--cs-border); background: var(--cs-surface); }
.reply-input { min-height: 80rpx; padding: 0 22rpx; flex: 1; font-size: 28rpx; }
.reply-send { display: flex; width: 128rpx; min-height: 80rpx; align-items: center; justify-content: center; font-size: 28rpx; line-height: normal; }
.reply-send[disabled] { opacity: .5; }
</style>
