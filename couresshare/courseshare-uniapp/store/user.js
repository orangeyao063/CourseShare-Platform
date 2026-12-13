// 全局用户态与鉴权（替代小程序 getApp().globalData / authService）。
// 用 Vue reactive 单例，页面通过 useUser() 读取，跨页面一致。
import { reactive } from 'vue'
import { getUserMe } from '@/api'
import { getToken, setToken, removeToken } from '@/api/request'

const state = reactive({
  user: null,
  isLoggedIn: false,
  authReady: false,
  token: getToken(),
  // 跨页面临时标记（替代 getApp().globalData.xxx）
  flags: {}
})

let _readyPromise = null

export function useUser() {
  return state
}

export function whenReady() {
  return _readyPromise || Promise.resolve(state.user)
}

export function setUser(user) {
  state.user = user
  state.isLoggedIn = !!user
}

export function setTokenAndUser(token, user) {
  setToken(token)
  state.token = token
  setUser(user)
}

export function logout() {
  removeToken()
  state.token = ''
  setUser(null)
}

export async function bootstrap() {
  if (state.token) {
    try {
      const me = await getUserMe()
      setUser(me)
    } catch (err) {
      // token 失效：清掉，回到未登录
      removeToken()
      state.token = ''
      setUser(null)
    }
  }
  state.authReady = true
  return state.user
}

_readyPromise = bootstrap()

export function setFlag(key, value) {
  state.flags[key] = value
}

export function getFlag(key) {
  return state.flags[key]
}
