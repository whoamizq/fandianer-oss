import { get, post } from '@/utils/request'

// 开发构建默认展示样例数据，发行构建强制使用真实接口和微信登录。
export const USE_MOCK = import.meta.env.DEV && import.meta.env.VITE_USE_MOCK !== 'false'
export const MOCK_LOGIN = import.meta.env.DEV && import.meta.env.VITE_MOCK_LOGIN !== 'false'
export const MOCK_LOGIN_CODE = 'mock_demo1'

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

/* ------------------------------------------------------------ 通用 */

const pad = (n) => String(n).padStart(2, '0')
const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const hms = (d) => `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
const today = () => ymd(new Date())

const dayShift = (n) => {
  const d = new Date()
  d.setDate(d.getDate() + n)
  return ymd(d)
}
const addDays = (date, n) => {
  const d = new Date(date + 'T00:00:00')
  d.setDate(d.getDate() + n)
  return ymd(d)
}
// 归到周一，和后端 StatService 的口径一致
const mondayOf = (date) => addDays(date, -((new Date(date + 'T00:00:00').getDay() + 6) % 7))

/* ------------------------------------------------------------ 假数据 */

const MOCK_DISHES = [
  { id: 1, name: '番茄炒蛋', coverUrl: '', lunchScore: 3, spicyLevel: 0, meatType: 2, estimateMinutes: 20, tasteTags: '下饭', mealTimeMask: 7, status: 1 },
  { id: 2, name: '土豆炖牛肉', coverUrl: '', lunchScore: 3, spicyLevel: 0, meatType: 3, estimateMinutes: 50, tasteTags: '下饭', mealTimeMask: 6, status: 1 },
  { id: 4, name: '青椒肉丝', coverUrl: '', lunchScore: 2, spicyLevel: 1, meatType: 2, estimateMinutes: 25, tasteTags: '下饭,香辣', mealTimeMask: 6, status: 1 },
  { id: 9, name: '蒜蓉西兰花', coverUrl: '', lunchScore: 1, spicyLevel: 0, meatType: 1, estimateMinutes: 15, tasteTags: '清淡', mealTimeMask: 6, status: 1 },
  { id: 14, name: '糖醋排骨', coverUrl: '', lunchScore: 3, spicyLevel: 0, meatType: 3, estimateMinutes: 45, tasteTags: '酸甜', mealTimeMask: 6, status: 1 },
  { id: 20, name: '蛋炒饭', coverUrl: '', lunchScore: 2, spicyLevel: 0, meatType: 2, estimateMinutes: 12, tasteTags: '下饭', mealTimeMask: 7, status: 1 }
]

const MOCK_INGREDIENTS = [
  { id: 1, name: '番茄', unit: '克', category: 1 },
  { id: 2, name: '土豆', unit: '个', category: 1 },
  { id: 3, name: '青椒', unit: '个', category: 1 },
  { id: 4, name: '西兰花', unit: '克', category: 1 },
  { id: 9, name: '茄子', unit: '个', category: 1 },
  { id: 10, name: '大蒜', unit: '克', category: 1 },
  { id: 11, name: '姜', unit: '克', category: 1 },
  { id: 12, name: '小葱', unit: '把', category: 1 },
  { id: 14, name: '鸡蛋', unit: '个', category: 2 },
  { id: 15, name: '猪里脊', unit: '克', category: 2 },
  { id: 16, name: '牛腩', unit: '克', category: 2 },
  { id: 17, name: '五花肉', unit: '克', category: 2 },
  { id: 21, name: '鸡胸肉', unit: '克', category: 2 },
  { id: 20, name: '排骨', unit: '克', category: 2 },
  { id: 23, name: '豆腐', unit: '克', category: 4 },
  { id: 24, name: '生抽', unit: '勺', category: 5 },
  { id: 28, name: '白糖', unit: '勺', category: 5 },
  { id: 29, name: '盐', unit: '适量', category: 5 },
  { id: 37, name: '食用油', unit: '毫升', category: 5 },
  { id: 38, name: '大米', unit: '克', category: 6 }
]

const mockDishStore = {}
const hiddenTemplates = new Set()
let mockDishId = 100

function sameMockDish(name, excludeId) {
  return Object.values(mockDishStore).find((dish) =>
    dish.id !== excludeId && dish.status !== 3 && dish.name.trim() === name.trim())
}
let mockPickSeq = 1

/* ------------------------------------------------------------ 认证 */

export function login(code) {
  if (USE_MOCK) {
    return sleep(300).then(() => ({
      token: 'mock-token-' + Date.now(),
      tokenName: 'fandianer-token',
      memberId: 1,
      nickname: '成员 A',
      avatarUrl: '',
      familyId: 1,
      role: 3,
      hasFamily: true
    }))
  }
  return post('/api/app/auth/login', { code })
}

export function getMe() {
  if (USE_MOCK) {
    return sleep(100).then(() => ({
      memberId: 1,
      nickname: '成员 A',
      avatarUrl: '',
      familyId: 1,
      role: 3,
      hasFamily: true
    }))
  }
  return get('/api/app/auth/me')
}

export function logout() {
  if (USE_MOCK) return sleep(80).then(() => true)
  return post('/api/app/auth/logout')
}

/* ------------------------------------------------------------ 家庭 */

export function familyInfo() {
  if (USE_MOCK) {
    return sleep(80).then(() => ({
      id: 1,
      name: '示例厨房',
      inviteCode: 'EKSNCW',
      inviteExpireTime: `${dayShift(3)}T12:00:00`,
      defaultServings: 2,
      spicyLimit: 1,
      avoidIngredients: '',
      budgetLevel: 2,
      inviteExpired: false,
      members: [
        { id: 1, nickname: '成员 A', avatarUrl: '', role: 3, roleText: '点单 + 做饭', tasteTags: '下饭', spicyLimit: 1, me: true },
        { id: 2, nickname: '成员 B', avatarUrl: '', role: 1, roleText: '负责点单', tasteTags: '清淡', spicyLimit: 1, me: false }
      ]
    }))
  }
  return get('/api/app/family/info')
}

export function familyCreate(name) {
  if (USE_MOCK) return familyInfo()
  return post('/api/app/family/create', { name })
}

export function familyJoin(inviteCode) {
  if (USE_MOCK) return familyInfo()
  return post('/api/app/family/join', { inviteCode })
}

export function familyUpdate(payload) {
  if (USE_MOCK) return familyInfo()
  return post('/api/app/family/update', payload)
}

export function familyInvite() {
  if (USE_MOCK) return familyInfo()
  return post('/api/app/family/invite')
}

/* ------------------------------------------------------------ 菜谱 */

// 同名优先家庭菜谱，保留首次出现的位置。随手记返回时优先显示刚保存的记录。
export function dedupeByName(list, addedId = 0) {
  const picked = new Map()
  for (const dish of list) {
    const key = dish.name?.trim() || dish.id
    const current = picked.get(key)
    if (!current || (current.template && !dish.template) || dish.id === addedId) {
      picked.set(key, dish)
    }
  }
  return [...picked.values()]
}

export function getRecommend(params = {}) {
  if (USE_MOCK) {
    const ids = new Set(String(params.exclude || '').split(',').map(Number))
    return getDishList({ status: 1, pageSize: 200 }).then(({ list }) => {
      const names = new Set(list.filter(d => ids.has(d.id)).map(d => d.name.trim().toLowerCase()))
      return dedupeByName(list.filter(d => !names.has(d.name.trim().toLowerCase()))).slice(0, params.limit || 3)
    })
  }
  return get('/api/app/dish/recommend', params)
}

export function getDishList(params = {}) {
  if (USE_MOCK) {
    const { keyword = '', pageNum = 1, pageSize = 20, scope, status } = params
    const dishes = scope === 2 ? [] : Object.values(mockDishStore)
    if (scope !== 1) {
      dishes.push(...MOCK_DISHES.filter((d) => !hiddenTemplates.has(d.id)).map((d) => ({ ...d, template: true })))
    }
    const matches = dishes.filter((dish) => dish.name.includes(keyword)
      && (status == null ? dish.status !== 3 : dish.status === status))
    const offset = (pageNum - 1) * pageSize
    return sleep(150).then(() => ({ total: matches.length, list: matches.slice(offset, offset + pageSize) }))
  }
  return get('/api/app/dish/list', params)
}

/* 公用推荐库：只读，想改先「加进我家」 */
export async function importDish(id) {
  if (USE_MOCK) {
    const template = await getDishDetail(id)
    const same = sameMockDish(template.name)
    if (same) return { id: same.id, name: same.name, created: false }
    const copyId = ++mockDishId
    mockDishStore[copyId] = { ...template, id: copyId, template: false }
    hiddenTemplates.delete(Number(id))
    return { id: copyId, name: template.name, created: true }
  }
  return post('/api/app/dish/import', { id })
}

export function hideDish(id) {
  if (USE_MOCK) {
    hiddenTemplates.add(Number(id))
    return Promise.resolve(true)
  }
  return post('/api/app/dish/hide', { id })
}

export function showAllDishes() {
  if (USE_MOCK) {
    const restored = hiddenTemplates.size
    hiddenTemplates.clear()
    return Promise.resolve({ restored })
  }
  return post('/api/app/dish/show-all', {})
}

export function getHiddenDishCount() {
  if (USE_MOCK) return sleep(60).then(() => ({ count: hiddenTemplates.size }))
  return get('/api/app/dish/hidden-count')
}

export function getDishDetail(id) {
  if (USE_MOCK) {
    const hit = mockDishStore[id]
    if (hit) return sleep(80).then(() => JSON.parse(JSON.stringify(hit)))
    const base = MOCK_DISHES.find((d) => d.id === Number(id)) || MOCK_DISHES[0]
    return sleep(80).then(() => ({
      ...base,
      template: true,
      cookingMethod: 3,
      oilLevel: 2,
      veggieRatio: 2,
      canPrepAhead: 0,
      avgPrepSeconds: 720,
      avgCookSeconds: 1080,
      cookCount: 7,
      lastCookDate: dayShift(-5),
      ingredients: [
        { ingredientId: 1, name: '番茄', amount: 200, unit: '克' },
        { ingredientId: 14, name: '鸡蛋', amount: 2, unit: '个' },
        { ingredientId: 28, name: '白糖', amount: 1, unit: '勺' },
        { ingredientId: 29, name: '盐', amount: 0, unit: '适量' },
        { ingredientId: 37, name: '食用油', amount: 10, unit: '毫升' }
      ]
    }))
  }
  return get('/api/app/dish/detail', { id })
}

export function updateDishStatus(id, status) {
  if (USE_MOCK) {
    if (mockDishStore[id]) mockDishStore[id].status = status
    return sleep(150).then(() => true)
  }
  return post('/api/app/dish/status', { id, status })
}

export function saveDish(payload, options = {}) {
  if (USE_MOCK) {
    const id = mockDishStore[payload.id]?.id
    if (!payload.allowDuplicate && mockDishStore[id]?.name !== payload.name && sameMockDish(payload.name, id)) {
      return Promise.reject(Object.assign(new Error('家庭中已有同名菜谱'), { code: 1004 }))
    }
    const savedId = id || ++mockDishId
    mockDishStore[savedId] = { ...payload, id: savedId, template: false, status: 1 }
    return sleep(300).then(() => ({ id: savedId }))
  }
  return post('/api/app/dish/save', payload, options)
}

export function getIngredientList() {
  if (USE_MOCK) return sleep(80).then(() => [...MOCK_INGREDIENTS])
  return get('/api/app/ingredient/list')
}

// 新建食材时显式传入 share，已有食材沿用原单位和可见范围。
export async function createIngredient(payload) {
  if (USE_MOCK) {
    const name = (payload.name || '').trim()
    const existing = MOCK_INGREDIENTS.find((i) => i.name === name)
    if (existing) return { ...existing, created: false }
    const item = {
      id: Date.now(),
      name,
      unit: payload.unit || '克',
      category: payload.category || 1,
      alwaysHave: 0
    }
    MOCK_INGREDIENTS.push(item)
    return { ...item, created: true }
  }
  return post('/api/app/ingredient/create', payload)
}

/* ------------------------------------------------------------ 点单 */

let mockCost = 0
let mockAccepted = false

function mockOrderVO(o = {}) {
  const session = mockCookStore[1]
  const dishes = (session?.dishes || MOCK_COOK_DISHES).map(d => ({
    ...d, isReplaced: 0, rating: d.rating || 0, sessionId: session?.id, sessionStatus: session?.status
  }))
  const status = session ? (session.status >= 4 ? 3 : 2) : (mockAccepted ? 1 : 0)
  return {
    id: 1,
    orderDate: today(),
    mealType: 1,
    mealTypeText: '午餐',
    round: 1,
    servings: 2,
    status,
    statusText: ['待接单', '已接单', '制作中', '已完成'][status],
    costAmount: mockCost,
    source: 1,
    note: '',
    dishCount: dishes.length,
    orderBy: 2,
    orderByName: '成员 B',
    estimateMinutes: 20,
    actualSeconds: 0,
    createTime: `${today()}T09:12:00`,
    dishes,
    ...o
  }
}

export function orderList(date) {
  if (USE_MOCK) return sleep(120).then(() => [mockOrderVO()])
  return get('/api/app/order/list', date ? { date } : {})
}

export function orderPending() {
  if (USE_MOCK) return sleep(100).then(() => mockCookStore[1]?.status >= 4 ? [] : [mockOrderVO()])
  return get('/api/app/order/pending')
}

export function orderDetail(id) {
  if (USE_MOCK) return sleep(100).then(() => mockOrderVO({ id }))
  return get('/api/app/order/detail', { id })
}

export function orderCreate(payload) {
  if (USE_MOCK) return sleep(200).then(() => ({ id: 1 }))
  return post('/api/app/order/create', payload)
}

export function orderAccept(id) {
  if (USE_MOCK) {
    mockAccepted = true
    return sleep(120).then(() => true)
  }
  return post('/api/app/order/accept', { id })
}

export function orderAddDish(payload) {
  if (USE_MOCK) return sleep(120).then(() => true)
  return post('/api/app/order/add-dish', payload)
}

export function orderCancel(id) {
  if (USE_MOCK) return sleep(120).then(() => true)
  return post('/api/app/order/cancel', { id })
}

export function orderReplace(payload) {
  if (USE_MOCK) return sleep(120).then(() => true)
  return post('/api/app/order/replace', payload)
}

export function orderRate(payload) {
  if (USE_MOCK) {
    const dish = mockCookStore[1]?.dishes.find(d => d.orderDishId === payload.orderDishId)
    if (dish) dish.rating = payload.rating
    return sleep(120).then(() => true)
  }
  return post('/api/app/order/rate', payload)
}

/** 改这一单的份数（聚会加人），只影响这一单的采购量 */
export function orderServings(id, servings) {
  if (USE_MOCK) return sleep(120).then(() => true)
  return post('/api/app/order/servings', { id, servings })
}

/** 记这一餐花了多少钱，amount 传 0 等于没记 */
export function orderCost(id, amount) {
  if (USE_MOCK) {
    mockCost = Number(amount)
    return sleep(120).then(() => true)
  }
  return post('/api/app/order/cost', { id, amount })
}

/* ------------------------------------------------------------ 采购清单 */

const MOCK_SHOPPING_GROUPS = [
  {
    category: 1,
    categoryName: '蔬菜',
    items: [
      { id: 1, ingredientId: 1, name: '番茄', amount: 500, unit: '克', sourceDesc: '番茄炒蛋 ×1', checkStatus: 1, checkedBy: 2, checkedByInitial: '成', checkedTime: `${dayShift(-1)}T18:32:00`, version: 1 },
      { id: 3, ingredientId: 3, name: '青椒', amount: 2, unit: '个', sourceDesc: '青椒肉丝 ×1', checkStatus: 0, checkedBy: null, checkedByInitial: '', checkedTime: null, version: 0 },
      { id: 5, ingredientId: 4, name: '西兰花', amount: 300, unit: '克', sourceDesc: '蒜蓉西兰花 ×1', checkStatus: 0, checkedBy: null, checkedByInitial: '', checkedTime: null, version: 0 }
    ]
  },
  {
    category: 2,
    categoryName: '肉禽蛋',
    items: [
      { id: 2, ingredientId: 14, name: '鸡蛋', amount: 4, unit: '个', sourceDesc: '番茄炒蛋 ×1', checkStatus: 0, checkedBy: null, checkedByInitial: '', checkedTime: null, version: 0 },
      { id: 4, ingredientId: 15, name: '猪里脊', amount: 200, unit: '克', sourceDesc: '青椒肉丝 ×1', checkStatus: 0, checkedBy: null, checkedByInitial: '', checkedTime: null, version: 0 }
    ]
  }
]

/* 这一顿要买什么：按订单算用量，勾选状态与本周清单同一条 */
export function getMealShopping(orderId) {
  if (USE_MOCK) return getShoppingList()
  return get('/api/app/shopping/meal', { orderId })
}

export function getShoppingList(weekStart) {
  if (USE_MOCK) {
    const groups = JSON.parse(JSON.stringify(MOCK_SHOPPING_GROUPS))
    const all = groups.reduce((acc, g) => acc.concat(g.items), [])
    return sleep(150).then(() => ({
      weekStart: weekStart || mondayOf(today()),
      total: all.length,
      checked: all.filter((i) => i.checkStatus === 1).length,
      haveAtHome: all.filter((i) => i.checkStatus === 2).length,
      groups
    }))
  }
  return get('/api/app/shopping/list', weekStart ? { weekStart } : {})
}

/**
 * 勾选。返回 { ok, msg, item }：
 * ok = false 说明别人先动过，item 是对方的版本，前端要拿它刷新这一行。
 */
export function checkShoppingItem(payload) {
  if (USE_MOCK) {
    return sleep(120).then(() => ({
      ok: true,
      msg: '',
      item: { id: payload.id, checkStatus: payload.checkStatus, version: (payload.version || 0) + 1 }
    }))
  }
  return post('/api/app/shopping/check', payload)
}

export function shoppingAdd(payload) {
  if (USE_MOCK) return sleep(120).then(() => ({ id: Date.now() }))
  return post('/api/app/shopping/add', payload)
}

export function shoppingRemove(id) {
  if (USE_MOCK) return sleep(100).then(() => true)
  return post('/api/app/shopping/remove', { id })
}

export function shoppingRebuild(weekStart) {
  if (USE_MOCK) return sleep(150).then(() => true)
  return post('/api/app/shopping/rebuild', weekStart ? { weekStart } : {})
}

/* ------------------------------------------------------------ 食材库 */

// 手动加购要选食材，食材是系统模板 + 自己家的合集，后端已经按分类排好
// 搜索词可选：不传就是全部，打字就当模糊匹配（复用上面同一个接口）
export function searchIngredient(keyword) {
  if (USE_MOCK) return getIngredientList().then((list) => list.filter((i) => i.name.includes(keyword || '')))
  return get('/api/app/ingredient/list', keyword ? { keyword } : {})
}

/* ------------------------------------------------------------ 做饭计时（顿级） */

const mockCookStore = {}
let mockSessionSeq = 100
let mockRunningSince = 0

function syncMockTimer(session) {
  if (mockRunningSince) {
    const seconds = Math.floor((Date.now() - mockRunningSince) / 1000)
    session.elapsedSeconds += seconds
    mockRunningSince += seconds * 1000
  }
  return session
}

const MOCK_COOK_DISHES = [
  { orderDishId: 1, dishId: 1, name: '番茄炒蛋', coverUrl: '', estimateMinutes: 20, done: false, doneTime: null },
  { orderDishId: 2, dishId: 9, name: '蒜蓉西兰花', coverUrl: '', estimateMinutes: 15, done: false, doneTime: null }
]

function mockSessionVO(o = {}) {
  return {
    id: mockSessionSeq,
    orderId: 1,
    orderDate: today(),
    mealType: 1,
    mealTypeText: '午餐',
    round: 1,
    title: '番茄炒蛋 等 2 道',
    coverUrl: '',
    status: 0,
    statusText: '待开始',
    startTime: null,
    elapsedSeconds: 0,
    totalSeconds: 0,
    pauseSeconds: 0,
    paused: false,
    currentStageType: 0,
    currentStageText: '',
    currentStageElapsed: 0,
    estimateMinutes: 35,
    isAbnormal: 0,
    isManual: 0,
    dishes: JSON.parse(JSON.stringify(MOCK_COOK_DISHES)),
    stages: [],
    ...o
  }
}

export function cookTodo() {
  if (USE_MOCK) {
    const s = mockCookStore[1]
    return sleep(100).then(() => !mockAccepted || s?.status >= 4 ? [] : [s || mockSessionVO({ id: null })])
  }
  return get('/api/app/cook/todo')
}

export function cookDetail(sessionId) {
  if (USE_MOCK) return sleep(80).then(() => syncMockTimer(mockCookStore[sessionId] || mockSessionVO({ id: sessionId })))
  return get('/api/app/cook/detail', { sessionId })
}

/** 厨房页按订单进：还没开始做饭时会话是 null，返回一个「待开始」的壳 */
export function cookDetailByOrder(orderId) {
  if (USE_MOCK) {
    const hit = Object.values(mockCookStore).find((s) => Number(s.orderId) === Number(orderId))
    return sleep(80).then(() => hit ? syncMockTimer(hit) : mockSessionVO({ id: null, orderId, status: 0, statusText: '待开始' }))
  }
  return get('/api/app/cook/detail', { orderId })
}

export function cookStart(orderId) {
  if (USE_MOCK) {
    const id = Number(orderId)
    if (mockCookStore[id]) return cookDetail(id)
    const now = new Date()
    mockRunningSince = now.getTime()
    const at = `${ymd(now)}T${hms(now)}`
    mockCookStore[id] = mockSessionVO({
      id,
      orderId,
      status: 1,
      statusText: '备菜中',
      startTime: at,
      currentStageType: 1,
      currentStageText: '备菜',
      stages: [{ type: 1, typeText: '备菜', startTime: at, endTime: null, durationSeconds: 0 }]
    })
    return sleep(150).then(() => mockCookStore[id])
  }
  return post('/api/app/cook/start', { orderId })
}

/** 勾一道菜「好了」，纯进度标记 */
export function cookDishDone({ orderId, orderDishId, done = true }) {
  if (USE_MOCK) {
    const hit = Object.values(mockCookStore).find((s) => Number(s.orderId) === Number(orderId))
    if (hit) {
      hit.dishes = hit.dishes.map((d) =>
        d.orderDishId === orderDishId ? { ...d, done, doneTime: done ? `${today()}T19:10:00` : null } : d
      )
    }
    return sleep(100).then(() => hit || mockSessionVO({ orderId }))
  }
  return post('/api/app/cook/dish-done', { orderId, orderDishId, done })
}

export function cookStage(sessionId, stageType) {
  if (USE_MOCK) {
    const s = mockCookStore[sessionId] || mockSessionVO({ id: sessionId })
    const names = { 1: '备菜', 2: '烹饪', 3: '收尾', 4: '完成' }
    syncMockTimer(s)
    s.status = stageType
    s.currentStageType = stageType
    s.currentStageText = names[stageType] || ''
    s.statusText = stageType === 4 ? '已完成' : `${s.currentStageText}中`
    mockCookStore[sessionId] = s
    return sleep(120).then(() => s)
  }
  return post('/api/app/cook/stage', { sessionId, stageType })
}

/** auto=true 表示「离开页面自动停的」，后端据此决定回来时能不能直接续上 */
export function cookPause(sessionId, auto = false) {
  if (USE_MOCK) {
    const s = mockCookStore[sessionId]
    if (s && !s.paused) {
      syncMockTimer(s)
      mockRunningSince = 0
      s.paused = true
      s.pausedAuto = !!auto
    }
    return sleep(80).then(() => s)
  }
  return post('/api/app/cook/pause', { sessionId, auto })
}

export function cookResume(sessionId) {
  if (USE_MOCK) {
    const s = mockCookStore[sessionId]
    if (s?.paused) {
      mockRunningSince = Date.now()
      s.paused = false
      s.pausedAuto = false
    }
    return sleep(80).then(() => s)
  }
  return post('/api/app/cook/resume', { sessionId })
}

export function cookFinish(sessionId) {
  if (USE_MOCK) {
    const s = mockCookStore[sessionId] || mockSessionVO({ id: sessionId })
    syncMockTimer(s)
    mockRunningSince = 0
    s.status = 4
    s.statusText = '已完成'
    s.totalSeconds = s.elapsedSeconds || 0
    return sleep(150).then(() => s)
  }
  return post('/api/app/cook/finish', { sessionId })
}

export function cookAbort(sessionId) {
  if (USE_MOCK) {
    mockRunningSince = 0
    mockCookStore[sessionId] = mockSessionVO({ id: sessionId, status: 5, statusText: '已中止' })
    return sleep(100).then(() => mockCookStore[sessionId])
  }
  return post('/api/app/cook/abort', { sessionId })
}

export function cookManual(payload) {
  if (USE_MOCK) return sleep(150).then(() => mockSessionVO({ isManual: 1, status: 4 }))
  return post('/api/app/cook/manual', payload)
}

export function cookManualCandidates(days = 7) {
  if (USE_MOCK) {
    return sleep(100).then(() => [
      {
        orderId: 101, name: '番茄炒蛋 等 2 道', dishCount: 2,
        orderDate: dayShift(-1), mealType: 2, mealTypeText: '晚餐', round: 1, servings: 2,
        orderStatus: 1, orderStatusText: '接了还没开始', sessionId: null, sessionStatus: null, startTime: null
      },
      {
        orderId: 102, name: '蒜蓉西兰花', dishCount: 1,
        orderDate: dayShift(-2), mealType: 1, mealTypeText: '午餐', round: 1, servings: 2,
        orderStatus: 2, orderStatusText: '正在做', sessionId: 9001, sessionStatus: 2, startTime: null
      }
    ])
  }
  return get('/api/app/cook/manual-candidates', { days })
}

/* ------------------------------------------------------------ 随机点菜 */

export function randomPick(params = {}) {
  if (USE_MOCK) {
    const pool = MOCK_DISHES.filter((d) => !(params.excludeDishIds || []).includes(d.id))
    const list = pool.length ? pool : MOCK_DISHES
    const dish = list[Math.floor(Math.random() * list.length)]
    return sleep(150).then(() => ({
      pickId: mockPickSeq++,
      dishId: dish.id,
      name: dish.name,
      coverUrl: '',
      lunchScore: dish.lunchScore,
      spicyLevel: dish.spicyLevel,
      estimateMinutes: dish.estimateMinutes,
      tasteTags: dish.tasteTags,
      reason: '当前时段常点，预计用时 25 分钟',
      candidateCount: list.length,
      rejectedCount: 0,
      maxReject: 5,
      exhausted: false,
      habits: [{ dishId: 1, name: '番茄炒蛋', count: 3 }]
    }))
  }
  return post('/api/app/random/pick', params)
}

// 返回剩余可换次数：{ remaining }
export function randomReject(pickId) {
  if (USE_MOCK) return sleep(80).then(() => ({ remaining: 4 }))
  return post('/api/app/random/reject', { pickId })
}

export function randomAccept(payload) {
  if (USE_MOCK) return sleep(200).then(() => ({ orderId: 1 }))
  return post('/api/app/random/accept', payload)
}

export function getHabits(mealType = 1) {
  if (USE_MOCK) {
    return sleep(80).then(() => [
      { dishId: 1, name: '番茄炒蛋', count: 3 },
      { dishId: 4, name: '青椒肉丝', count: 2 },
      { dishId: 9, name: '蒜蓉西兰花', count: 1 }
    ])
  }
  return get('/api/app/random/habits', { mealType })
}

/* ------------------------------------------------------------ 统计 */

function mockStages(total) {
  const raw = [
    { type: 1, typeText: '备菜', seconds: Math.round(total * 0.3) },
    { type: 2, typeText: '烹饪', seconds: Math.round(total * 0.5) },
    { type: 3, typeText: '收尾', seconds: Math.round(total * 0.2) }
  ]
  return raw.map((s) => ({ ...s, percent: total ? Math.round((s.seconds / total) * 100) : 0 }))
}

function mockRecord(id, dishName, total, extra = {}) {
  const dishes = (extra.dishes || [{ dishId: id, name: dishName, coverUrl: '', rating: 0, doneTime: null }])
  return {
    sessionId: id,
    orderId: id,
    mealTypeText: '晚餐',
    dishName,
    coverUrl: '',
    dishCount: dishes.length,
    totalSeconds: total,
    totalMinutes: Math.round(total / 60),
    pauseSeconds: 0,
    rating: 0,
    endTime: `${dayShift(0)}T18:40:00`,
    manual: false,
    stages: mockStages(total),
    dishes,
    ...extra
  }
}

const MOCK_DAILY = {
  [dayShift(0)]: {
    hasCook: true,
    veggieLevel: 2,
    veggieText: '中',
    friedCount: 0,
    streakDays: 6,
    sessions: [
      mockRecord(12, '番茄炒蛋 等 2 道', 1580, {
        pauseSeconds: 66,
        endTime: `${dayShift(0)}T18:42:10`,
        dishes: [
          { dishId: 1, name: '番茄炒蛋', coverUrl: '', rating: 5, doneTime: `${dayShift(0)}T18:20:00` },
          { dishId: 9, name: '蒜蓉西兰花', coverUrl: '', rating: 4, doneTime: `${dayShift(0)}T18:34:00` }
        ]
      })
    ]
  },
  [dayShift(-1)]: {
    hasCook: true,
    veggieLevel: 1,
    veggieText: '低',
    friedCount: 1,
    streakDays: 5,
    sessions: [mockRecord(11, '土豆炖牛肉', 3120, { manual: true, endTime: `${dayShift(-1)}T19:10:00` })]
  }
}

export function getStatDaily(date) {
  if (USE_MOCK) {
    const key = date || today()
    const hit = MOCK_DAILY[key]
    const sessions = hit ? hit.sessions : []
    const totalSeconds = sessions.reduce((sum, s) => sum + s.totalSeconds, 0)
    const dishCount = sessions.reduce((sum, s) => sum + (s.dishCount || 0), 0)
    return sleep(120).then(() => ({
      date: key,
      hasCook: sessions.length > 0,
      totalSeconds,
      totalMinutes: Math.round(totalSeconds / 60),
      dishCount,
      mealCount: sessions.length,
      // 平均一顿，不是平均一道菜
      avgSeconds: sessions.length ? Math.round(totalSeconds / sessions.length) : 0,
      veggieLevel: hit ? hit.veggieLevel : 0,
      veggieText: hit ? hit.veggieText : '暂无',
      friedCount: hit ? hit.friedCount : 0,
      streakDays: hit ? hit.streakDays : 0,
      spendAmount: hit ? hit.spendAmount || 0 : 0,
      sessions
    }))
  }
  return get('/api/app/stat/daily', date ? { date } : {})
}

export function getStatWeekly(weekStart) {
  if (USE_MOCK) {
    const monday = mondayOf(today())
    const ws = weekStart ? mondayOf(weekStart) : monday
    const isThisWeek = ws === monday
    const counts = [1, 0, 2, 0, 1, 1, 2]
    const days = [0, 1, 2, 3, 4, 5, 6].map((n) => {
      const dishCount = isThisWeek ? counts[n] : 0
      return { date: addDays(ws, n), dishCount, cooked: dishCount > 0 }
    })

    // 历史周按「没开火」返回，句式和真实后端一样只给一句
    if (!isThisWeek) {
      return sleep(120).then(() => ({
        weekStart: ws,
        weekEnd: addDays(ws, 6),
        cookCount: 0,
        dishCount: 0,
        totalMinutes: 0,
        avgMinutes: 0,
        spendAmount: 0,
        costedMeals: 0,
        avgCostPerMeal: 0,
        veggieLevel: 0,
        veggieText: '暂无',
        friedCount: 0,
        streakDays: 0,
        topDish: null,
        sentences: ['本周还没开火，去点一道菜吧。'],
        days
      }))
    }

    return sleep(120).then(() => ({
      weekStart: ws,
      weekEnd: addDays(ws, 6),
      cookCount: 4,
      dishCount: 7,
      totalMinutes: 152,
      avgMinutes: 38,
      spendAmount: 186.5,
      costedMeals: 4,
      avgCostPerMeal: 46.63,
      veggieLevel: 3,
      veggieText: '高',
      friedCount: 1,
      streakDays: 6,
      topDish: { dishId: 1, name: '番茄炒蛋', count: 2 },
      sentences: [
        '本周做了 4 顿饭，平均 38 分钟。',
        '蔬菜占比 高，油炸 1 次。',
        '最常做的是番茄炒蛋，本周做了 2 次。'
      ],
      days
    }))
  }
  return get('/api/app/stat/weekly', weekStart ? { weekStart } : {})
}
