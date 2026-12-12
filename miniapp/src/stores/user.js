import { defineStore } from 'pinia'
import { login as apiLogin, getMe } from '@/api'
import { getToken, setToken, clearToken } from '@/utils/request'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: getToken(),
    memberId: 0,
    familyId: 0,
    nickname: '',
    avatarUrl: '',
    role: 3, // 1点单人 2做饭人 3双角色
    hasFamily: false
  }),

  getters: {
    isLogin: (s) => !!s.token,
    isCooker: (s) => s.role === 2 || s.role === 3
  },

  actions: {
    async login(code) {
      const res = await apiLogin(code)
      this.applyAuth(res)
      return res
    },

    applyAuth(res) {
      this.token = res.token
      this.memberId = res.memberId
      this.familyId = res.familyId
      this.nickname = res.nickname || ''
      this.role = res.role || 3
      this.hasFamily = !!res.hasFamily
      setToken(res.token)
    },

    async refresh() {
      const me = await getMe()
      this.memberId = me.memberId
      this.familyId = me.familyId
      this.nickname = me.nickname || this.nickname
      this.role = me.role || this.role
      this.hasFamily = !!me.hasFamily
      return me
    },

    logout() {
      clearToken()
      this.$reset()
      uni.reLaunch({ url: '/pages/login/index' })
    }
  }
})
