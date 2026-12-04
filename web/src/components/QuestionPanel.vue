<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { deleteJSON, getJSON, patchJSON, postSSE } from '../api'

const props = defineProps({
  resumeId: { type: Number, default: null },
  activeResume: { type: Object, default: null }
})
const emit = defineEmits(['need-resume'])

const list = ref([])
const count = ref(8)
const focus = ref('自动匹配简历技术栈')
const generating = ref(false)
const received = ref(0)
const error = ref('')

const FOCUS_OPTIONS = [
  '自动匹配简历技术栈',
  'Java 基础与集合、并发',
  '框架原理（Spring / Spring Boot）',
  '数据库与索引优化',
  '缓存与消息中间件',
  '项目深挖与架构设计',
  '算法与数据结构'
]

const masteredCount = computed(() => list.value.filter(q => q.mastered).length)
const openMap = ref({})

watch(() => props.resumeId, () => load(), { immediate: true })

async function load() {
  try {
    const url = props.resumeId ? `/api/questions?resumeId=${props.resumeId}` : '/api/questions'
    list.value = await getJSON(url)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function generate() {
  if (!props.resumeId) {
    ElMessage.warning('先导入并选择一份简历')
    emit('need-resume')
    return
  }
  generating.value = true
  received.value = 0
  error.value = ''
  try {
    await postSSE('/api/questions/generate', {
      resumeId: props.resumeId,
      count: count.value,
      focus: focus.value
    }, (event, data) => {
      if (event === 'item') {
        list.value.unshift({ ...data, fresh: true })
        received.value += 1
        setTimeout(() => { const t = list.value.find(x => x.id === data.id); if (t) t.fresh = false }, 600)
      } else if (event === 'done') {
        ElMessage.success(`已生成 ${data.count} 道题并入库`)
      } else if (event === 'error') {
        error.value = data.message
        ElMessage.error(data.message)
      }
    })
  } catch (e) {
    error.value = e.message
    ElMessage.error(e.message)
  } finally {
    generating.value = false
  }
}

async function toggleMastered(q) {
  try {
    const updated = await patchJSON(`/api/questions/${q.id}/mastered`, { mastered: !q.mastered })
    q.mastered = updated.mastered
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function remove(q) {
  try {
    await deleteJSON(`/api/questions/${q.id}`)
    list.value = list.value.filter(x => x.id !== q.id)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function toggleAnswer(q) {
  openMap.value[q.id] = !openMap.value[q.id]
}
</script>

<template>
  <div class="panel">
  <div class="card">
    <h2>生成技术面题库</h2>
    <p class="desc">模型按简历技术栈一题一行输出，解析出一道就立刻推给前端并入库，不用等全部生成完</p>

    <div class="q-toolbar">
      <div class="field" style="flex: 0 0 150px; margin: 0">
        <label class="field-label">题目数量</label>
        <el-select v-model="count" style="width: 100%">
          <el-option v-for="n in [5, 8, 10, 12, 15]" :key="n" :label="n + ' 道'" :value="n" />
        </el-select>
      </div>
      <div class="field" style="flex: 1 1 240px; margin: 0">
        <label class="field-label">侧重方向</label>
        <el-select v-model="focus" style="width: 100%" allow-create filterable>
          <el-option v-for="f in FOCUS_OPTIONS" :key="f" :label="f" :value="f" />
        </el-select>
      </div>
      <div class="field" style="flex: 0 0 auto; margin: 0">
        <label class="field-label">&nbsp;</label>
        <el-button type="primary" :loading="generating" @click="generate">
          {{ generating ? '生成中…' : '生成预测题' }}
        </el-button>
      </div>
    </div>

    <p v-if="activeResume" class="hint" style="margin: 10px 0 0">
      当前简历：<b>{{ activeResume.title }}</b>
      <span v-if="generating"> · 已收到 {{ received }} 道</span>
    </p>
    <p v-if="error" class="hint" style="color: var(--red); margin-top: 8px">{{ error }}</p>
  </div>

  <div class="card">
    <h2>我的题库 <span class="hint">（{{ list.length }} 道）</span></h2>
    <div class="progress-line">
      <el-progress
        :percentage="list.length ? Math.round(masteredCount / list.length * 100) : 0"
        :stroke-width="8"
        style="flex: 1; max-width: 280px"
      />
      <span>已掌握 {{ masteredCount }} / {{ list.length }}</span>
    </div>

    <div v-if="!list.length" class="empty">还没有题目，先在上面生成一组</div>

    <div v-for="q in list" :key="q.id" class="q-card" :class="{ fresh: q.fresh }">
      <div class="q-head">
        <span class="chip-topic" v-if="q.topic">{{ q.topic }}</span>
        <span class="chip-diff" :class="'d-' + q.difficulty">{{ q.difficulty }}</span>
        <span v-if="q.point" class="hint">考察点：{{ q.point }}</span>
      </div>
      <p class="q-title">{{ q.question }}</p>

      <div v-if="openMap[q.id]" class="q-answer">{{ q.answer }}</div>

      <div class="q-foot">
        <div style="display: flex; gap: 14px; align-items: center">
          <el-button text size="small" @click="toggleAnswer(q)">
            {{ openMap[q.id] ? '收起答案' : '看参考答案' }}
          </el-button>
          <el-checkbox :model-value="!!q.mastered" @change="toggleMastered(q)">已掌握</el-checkbox>
        </div>
        <el-button text size="small" style="color: var(--sub)" @click="remove(q)">删除</el-button>
      </div>
    </div>
  </div>
  </div>
</template>
