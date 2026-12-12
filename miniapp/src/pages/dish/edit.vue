<template>
  <view class="fd-page edit">
    <!-- 封面 + 菜名 -->
    <view class="card">
      <view class="cover" @tap="chooseCover">
        <image v-if="form.coverUrl" :src="form.coverUrl" class="cover__img" mode="aspectFill" />
        <text v-else class="cover__ph">{{ coverEmoji }}</text>
        <text class="cover__tip">{{ form.coverUrl ? '点一下换一张' : '添加菜品封面' }}</text>
      </view>
      <input
        :value="form.name"
        class="name"
        placeholder="菜名，比如 番茄炒蛋"
        placeholder-class="ph"
        :maxlength="20"
        @input="onNameInput"
      />
      <text v-if="quick" class="quicktip">只填个名字就能记下来，别的以后想补再补</text>

      <!-- 打名字的时候顺手查一下：别把同一道菜建两遍 -->
      <view v-if="sameList.length" class="same">
        <text class="same__tip">菜谱里已经有：</text>
        <view class="same__items">
          <text v-for="s in sameList" :key="s.id" class="same__item" @tap="gotoDish(s)">
            {{ s.name }}
          </text>
        </view>
        <text class="same__hint">点一下能直接打开它，加食材改标签都在那儿</text>
      </view>
    </view>

    <!-- 单选分段 -->
    <view v-if="!quick" class="card">
      <view v-for="seg in segments" :key="seg.key" class="field">
        <text class="field__label">{{ seg.label }}</text>
        <view class="chips">
          <view
            v-for="opt in seg.options"
            :key="opt.value"
            class="chip"
            :class="{ 'chip--on': form[seg.key] === opt.value }"
            @tap="form[seg.key] = opt.value"
          >
            {{ opt.label }}
          </view>
        </view>
      </view>
    </view>

    <!-- 多选：口味 + 时段 -->
    <view class="card">
      <view class="field">
        <text class="field__label">口味标签（可多选）</text>
        <view class="chips">
          <view
            v-for="t in TASTES"
            :key="t"
            class="chip"
            :class="{ 'chip--on': form.tasteTags.includes(t) }"
            @tap="toggleTaste(t)"
          >
            {{ t }}
          </view>
        </view>
      </view>

      <view class="field">
        <text class="field__label">适合哪一餐</text>
        <view class="chips">
          <view
            v-for="m in MEALS"
            :key="m.bit"
            class="chip"
            :class="{ 'chip--on': hasMeal(m.bit) }"
            @tap="toggleMeal(m.bit)"
          >
            {{ m.label }}
          </view>
        </view>
      </view>
    </view>

    <!-- 耗时 + 提前做 -->
    <view class="card">
      <view class="field field--row">
        <text class="field__label">大概多久能做好</text>
        <view class="stepper">
          <text class="stepper__btn" @tap="stepMinutes(-5)">−</text>
          <text class="stepper__val">{{ form.estimateMinutes }} 分钟</text>
          <text class="stepper__btn" @tap="stepMinutes(5)">＋</text>
        </view>
      </view>
      <view class="field field--row field--last">
        <text class="field__label">可以提前一晚做好</text>
        <switch :checked="form.canPrepAhead === 1" color="#FF7A45" @change="onPrepAhead" />
      </view>
    </view>

    <!-- 食材 -->
    <view v-if="!quick" class="card">
      <view class="card__head">
        <text class="card__title">食材</text>
        <text class="card__hint">{{ form.ingredients.length }} 样 · 按 1 人份填</text>
      </view>

      <view v-for="(ing, i) in form.ingredients" :key="ing.ingredientId + '-' + i" class="ing">
        <text class="ing__name">{{ ing.name }}</text>
        <input
          class="ing__amount"
          type="digit"
          :value="String(ing.amount)"
          @input="onAmountInput(i, $event)"
        />
        <text class="ing__unit">{{ ing.unit }}</text>
        <text class="ing__del" @tap="removeIng(i)">✕</text>
      </view>

      <view v-if="!form.ingredients.length" class="ing__empty">还没加食材，点下面加两样</view>

      <view class="add-ing" @tap="openPicker">＋ 添加食材</view>
    </view>

    <view class="fd-btn save" @tap="save">{{ quick ? '记进菜谱，回去点它' : '存下这道菜' }}</view>
    <text class="hint">{{ quick ? '没填食材的菜不会自动进采购清单，做过两次再补也不迟' : '保存后可在点单页选择这道菜' }}</text>

    <!-- 食材选择弹层 -->
    <view v-if="pickerVisible" class="mask" @tap="closePicker">
      <view class="sheet" @tap.stop>
        <view class="sheet__head">
          <text class="sheet__title">选食材</text>
          <text class="sheet__close" @tap="closePicker">✕</text>
        </view>
        <scroll-view scroll-y class="sheet__body">
          <view v-for="g in ingredientGroups" :key="g.category" class="group">
            <text class="group__title">{{ g.name }}</text>
            <view class="group__items">
              <view
                v-for="ing in g.items"
                :key="ing.id"
                class="pick"
                :class="{ 'pick--on': hasIngredient(ing.id) }"
                @tap="addIngredient(ing)"
              >
                {{ ing.name }}
              </view>
            </view>
          </view>
        </scroll-view>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, reactive, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getDishDetail, saveDish, getIngredientList, getDishList, USE_MOCK } from '@/api'
import { uploadFile } from '@/utils/request'

const TASTES = ['下饭', '清淡', '酸甜', '香辣', '汤水']
const MEALS = [
  { label: '早餐', bit: 1 },
  { label: '午餐', bit: 2 },
  { label: '晚餐', bit: 4 },
  { label: '夜宵', bit: 8 }
]
const CATEGORY = { 1: '蔬菜', 2: '肉禽蛋', 3: '水产', 4: '豆制品', 5: '调料', 6: '干货米面' }

const segments = [
  {
    key: 'lunchScore',
    label: '带饭友好度',
    options: [
      { label: '优 · 复热也好吃', value: 3 },
      { label: '良 · 凑合', value: 2 },
      { label: '差 · 只适合现吃', value: 1 }
    ]
  },
  {
    key: 'spicyLevel',
    label: '辣度',
    options: [
      { label: '不辣', value: 0 },
      { label: '微辣', value: 1 },
      { label: '中辣', value: 2 },
      { label: '重辣', value: 3 }
    ]
  },
  {
    key: 'meatType',
    label: '荤素',
    options: [
      { label: '纯素', value: 1 },
      { label: '半荤', value: 2 },
      { label: '纯荤', value: 3 }
    ]
  },
  {
    key: 'veggieRatio',
    label: '蔬菜占比',
    options: [
      { label: '低', value: 1 },
      { label: '中', value: 2 },
      { label: '高', value: 3 }
    ]
  },
  {
    key: 'cookingMethod',
    label: '做法',
    options: [
      { label: '蒸', value: 1 },
      { label: '煮', value: 2 },
      { label: '炒', value: 3 },
      { label: '煎', value: 4 },
      { label: '炸', value: 5 },
      { label: '烤', value: 6 },
      { label: '凉拌', value: 7 },
      { label: '炖', value: 8 },
      { label: '焖', value: 9 },
      { label: '烧', value: 10 },
      { label: '卤', value: 11 }
    ]
  },
  {
    key: 'oilLevel',
    label: '油量',
    options: [
      { label: '少', value: 1 },
      { label: '中', value: 2 },
      { label: '多', value: 3 }
    ]
  }
]

const form = reactive({
  id: 0,
  name: '',
  coverUrl: '',
  lunchScore: 3,
  spicyLevel: 0,
  meatType: 2,
  veggieRatio: 2,
  cookingMethod: 3,
  oilLevel: 2,
  tasteTags: [],
  mealTimeMask: 6,
  estimateMinutes: 30,
  canPrepAhead: 0,
  status: 1,
  ingredients: []
})

const allIngredients = ref([])
const pickerVisible = ref(false)
const saving = ref(false)
// 快速模式：只想把今天的菜记下来，不想填一张表。默认值直接顶上（午+晚、30 分钟、炒）
const quick = ref(false)
// 输入菜名时模糊查重：已经有的就别再建一道
const sameList = ref([])
// 用户已经点过「再建一道」，这次不再问第二遍
const confirmDup = ref(false)
let nameTimer = null

const coverEmoji = computed(() => {
  if (form.meatType === 1) return '🥦'
  if (form.meatType === 3) return '🍖'
  return '🍳'
})

const ingredientGroups = computed(() => {
  const map = {}
  allIngredients.value.forEach((i) => {
    const c = i.category || 1
    if (!map[c]) map[c] = []
    map[c].push(i)
  })
  return Object.keys(map)
    .map(Number)
    .sort((a, b) => a - b)
    .map((c) => ({ category: c, name: CATEGORY[c] || '其他', items: map[c] }))
})

onLoad(async (q) => {
  quick.value = q.quick === '1' && !q.id
  if (quick.value) {
    uni.setNavigationBarTitle({ title: '随手记一道' })
    // 使用搜索词预填菜名
    if (q.name) form.name = decodeURIComponent(q.name)
    // 不拉食材库：这一步就不问食材，省一次请求也省一层等待
    if (q.id) await loadDish(q.id)
    return
  }
  try {
    allIngredients.value = await getIngredientList()
  } catch (e) {
    allIngredients.value = []
  }
  if (q.id) await loadDish(q.id)
})

async function loadDish(id) {
  try {
    const d = await getDishDetail(id)
    Object.assign(form, {
      ...d,
      tasteTags: d.tasteTags ? String(d.tasteTags).split(',').filter(Boolean) : [],
      ingredients: (d.ingredients || []).map((i) => ({ ...i }))
    })
  } catch (e) {
    uni.showToast({ title: '没读到这道菜', icon: 'none' })
  }
}

/* ------------------------------------------------------------ 菜名查重 */

function onNameInput(e) {
  form.name = e.detail.value
  checkSame()
}

// 停手 300ms 再查，一个字一个请求没必要
function checkSame() {
  clearTimeout(nameTimer)
  const kw = form.name.trim()
  if (!kw) {
    sameList.value = []
    return
  }
  nameTimer = setTimeout(async () => {
    try {
      const res = await getDishList({ pageNum: 1, pageSize: 5, keyword: kw })
      // 编辑已有的菜时，它自己不算「已经有了」
      sameList.value = (res?.list || []).filter((d) => Number(d.id) !== Number(form.id))
    } catch (e) {
      sameList.value = []
    }
  }, 300)
}

function gotoDish(d) {
  uni.navigateTo({ url: `/pages/dish/detail?id=${d.id}` })
}

function chooseCover() {
  uni.chooseImage({
    count: 1,
    sizeType: ['compressed'],
    success: async (res) => {
      const path = res.tempFilePaths[0]
      // 假数据模式只做本地预览；接真后端时直接上传，拿回可持久化的 url
      if (USE_MOCK) {
        form.coverUrl = path
        return
      }
      uni.showLoading({ title: '上传中', mask: true })
      try {
        const file = await uploadFile(path, 'dish')
        form.coverUrl = file.url
      } catch (e) {
        // uploadFile 内部已提示
      } finally {
        uni.hideLoading()
      }
    }
  })
}

function toggleTaste(t) {
  const i = form.tasteTags.indexOf(t)
  if (i > -1) form.tasteTags.splice(i, 1)
  else form.tasteTags.push(t)
}

function hasMeal(bit) {
  return (form.mealTimeMask & bit) === bit
}

function toggleMeal(bit) {
  form.mealTimeMask = hasMeal(bit) ? form.mealTimeMask & ~bit : form.mealTimeMask | bit
}

function stepMinutes(delta) {
  const next = form.estimateMinutes + delta
  form.estimateMinutes = Math.min(180, Math.max(5, next))
}

function onPrepAhead(e) {
  form.canPrepAhead = e.detail.value ? 1 : 0
}

function openPicker() {
  pickerVisible.value = true
}

function closePicker() {
  pickerVisible.value = false
}

function hasIngredient(id) {
  return form.ingredients.some((i) => i.ingredientId === id)
}

function addIngredient(ing) {
  if (hasIngredient(ing.id)) {
    uni.showToast({ title: '已经加过了', icon: 'none' })
    return
  }
  form.ingredients.push({
    ingredientId: ing.id,
    name: ing.name,
    amount: ing.unit === '适量' ? 0 : 100,
    unit: ing.unit
  })
  // #ifdef MP-WEIXIN
  uni.vibrateShort({ type: 'light' })
  // #endif
}

function removeIng(index) {
  form.ingredients.splice(index, 1)
}

function onAmountInput(index, e) {
  form.ingredients[index].amount = e.detail.value
}

async function save() {
  if (saving.value) return

  if (!form.name.trim()) {
    uni.showToast({ title: '先起个名字', icon: 'none' })
    return
  }
  // 快速模式不问餐次和食材：餐次用默认（午+晚），食材空着也能存——
  // 后端 DishSaveDTO 只强校验菜名，食材是后补的
  if (!quick.value) {
    if (!form.mealTimeMask) {
      uni.showToast({ title: '至少选一餐', icon: 'none' })
      return
    }
    if (!form.ingredients.length) {
      uni.showToast({ title: '加一样食材吧', icon: 'none' })
      return
    }
  }

  // 名字一模一样还硬要建，就再问一句——查重是提示，不是拦路
  const dup = sameList.value.find((d) => d.name.trim() === form.name.trim())
  if (dup && !confirmDup.value) {
    uni.showModal({
      title: `已经有「${dup.name}」了`,
      content: '还要再建一道吗？想加食材、改标签的话，直接点下面已有的那道就行。',
      confirmText: '再建一道',
      cancelText: '我去看看',
      success: (res) => {
        if (res.confirm) {
          confirmDup.value = true
          save()
        } else {
          gotoDish(dup)
        }
      }
    })
    return
  }

  saving.value = true
  try {
    await saveDish({
      ...form,
      name: form.name.trim(),
      tasteTags: form.tasteTags.join(','),
      // 输入框里拿到的是字符串，后端是 BigDecimal，空值直接给 0（= 适量）
      ingredients: form.ingredients.map((i) => ({
        ingredientId: i.ingredientId,
        amount: Number(i.amount) || 0,
        unit: i.unit
      }))
    })
    uni.showToast({ title: '记下了', icon: 'none' })
    setTimeout(() => uni.navigateBack(), 600)
  } catch (e) {
    // request 层已提示
  } finally {
    saving.value = false
  }
}
</script>

<style lang="scss" scoped>
.quicktip {
  display: block;
  font-size: 21rpx;
  color: $fd-text-weak;
  margin-top: $fd-gap-sm;
}

.same {
  margin-top: $fd-gap-md;
  padding-top: $fd-gap-md;
  border-top: 2rpx solid #f5f0ea;

  &__tip {
    font-size: 22rpx;
    color: $fd-text-weak;
  }

  &__items {
    display: flex;
    flex-wrap: wrap;
    margin-top: $fd-gap-sm;
  }

  &__item {
    font-size: 24rpx;
    color: $fd-primary;
    background: rgba(255, 122, 69, 0.08);
    border-radius: 999rpx;
    padding: 8rpx 22rpx;
    margin: 0 $fd-gap-sm $fd-gap-sm 0;
  }

  &__hint {
    display: block;
    font-size: 20rpx;
    color: $fd-text-weak;
    margin-top: 2rpx;
  }
}

.card {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-lg;

  &__head {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    margin-bottom: $fd-gap-md;
  }

  &__title {
    font-size: 30rpx;
    font-weight: 600;
  }

  &__hint {
    font-size: 22rpx;
    color: $fd-text-weak;
  }
}

.cover {
  height: 300rpx;
  border-radius: 16rpx;
  background: #fff3e8;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;

  &__img {
    width: 100%;
    height: 100%;
    border-radius: 16rpx;
  }

  &__ph {
    font-size: 88rpx;
  }

  &__tip {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-sm;
  }
}

.name {
  margin-top: $fd-gap-lg;
  font-size: 34rpx;
  font-weight: 600;
  height: 60rpx;
}

.ph {
  color: $fd-text-weak;
  font-weight: 400;
}

.field {
  margin-bottom: $fd-gap-lg;

  &--last {
    margin-bottom: 0;
  }

  &--row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: $fd-gap-md;
  }

  &__label {
    display: block;
    font-size: 24rpx;
    color: $fd-text-sub;
    margin-bottom: $fd-gap-sm;
  }
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: $fd-gap-sm;
}

.chip {
  padding: 12rpx 24rpx;
  border-radius: $fd-radius-tag;
  background: #f7f7f7;
  font-size: 24rpx;
  color: $fd-text-sub;

  &--on {
    background: $fd-primary;
    color: #fff;
  }
}

.stepper {
  display: flex;
  align-items: center;

  &__btn {
    width: 56rpx;
    height: 56rpx;
    line-height: 52rpx;
    text-align: center;
    border-radius: 50%;
    background: #f7f7f7;
    font-size: 32rpx;
    color: $fd-text-sub;
  }

  &__val {
    min-width: 140rpx;
    text-align: center;
    font-size: 28rpx;
  }
}

.ing {
  display: flex;
  align-items: center;
  padding: $fd-gap-sm 0;
  border-bottom: 2rpx solid $fd-line;

  &__name {
    flex: 1;
    font-size: 28rpx;
  }

  &__amount {
    width: 120rpx;
    text-align: right;
    font-size: 28rpx;
    color: $fd-text;
  }

  &__unit {
    width: 90rpx;
    text-align: right;
    font-size: 24rpx;
    color: $fd-text-weak;
  }

  &__del {
    width: 60rpx;
    text-align: right;
    font-size: 24rpx;
    color: $fd-text-weak;
  }

  &__empty {
    font-size: 24rpx;
    color: $fd-text-weak;
    padding: $fd-gap-md 0;
  }
}

.add-ing {
  margin-top: $fd-gap-md;
  height: 80rpx;
  line-height: 80rpx;
  text-align: center;
  border: 2rpx dashed #ffd2b8;
  border-radius: $fd-radius-btn;
  color: $fd-primary;
  font-size: 26rpx;
}

.save {
  margin-top: $fd-gap-xl;
  opacity: 1;
}

.hint {
  display: block;
  text-align: center;
  font-size: 22rpx;
  color: $fd-text-weak;
  margin-top: $fd-gap-md;
}

/* 弹层 */
.mask {
  position: fixed;
  left: 0;
  right: 0;
  top: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.4);
  z-index: 100;
  display: flex;
  align-items: flex-end;
}

.sheet {
  width: 100%;
  height: 70vh;
  background: $fd-bg;
  border-radius: 32rpx 32rpx 0 0;
  padding: $fd-gap-lg;
  display: flex;
  flex-direction: column;

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: $fd-gap-md;
  }

  &__title {
    font-size: 32rpx;
    font-weight: 600;
  }

  &__close {
    font-size: 28rpx;
    color: $fd-text-weak;
    padding: 0 $fd-gap-xs;
  }

  &__body {
    flex: 1;
    height: 0;
  }
}

.group {
  margin-bottom: $fd-gap-lg;

  &__title {
    display: block;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-bottom: $fd-gap-sm;
  }

  &__items {
    display: flex;
    flex-wrap: wrap;
    gap: $fd-gap-sm;
  }
}

.pick {
  padding: 14rpx 26rpx;
  border-radius: $fd-radius-tag;
  background: #fff;
  font-size: 26rpx;
  color: $fd-text;

  &--on {
    background: $fd-good-bg;
    color: $fd-good-fg;
  }
}
</style>
