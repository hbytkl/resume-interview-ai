<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { deleteJSON, getJSON, postSSE } from '../api'

const props = defineProps({
  resumeId: { type: Number, default: null },
  activeResume: { type: Object, default: null }
})
const emit = defineEmits(['need-resume'])

const SCENES = [
  { key: '初面', desc: 'HR 初面：稳定性、动机、匹配度' },
  { key: '群面', desc: '群面：协作、角色、推动共识' },
  { key: '技术面', desc: '技术面：技术栈深度、项目难点' },
  { key: '终面', desc: '终面：业务理解、长期规划' }
]

const scene = ref('技术面')
const style = ref('专业稳重')
const duration = ref('1分钟')
const focus = ref('技术能力与代表项目')

const streaming = ref(false)
const content = ref('')
const charCount = computed(() => content.value.length)
const history = ref([])
const error = ref('')

const STYLES = ['专业稳重', '亲和自然', '自信有冲劲', '简洁干练', '真诚谦虚']
const DURATIONS = ['30秒', '1分钟', '2分钟', '3分钟']
const FOCUSES = ['技术能力与代表项目', '业务价值与结果', '学习能力与成长', '团队协作与沟通', '求职动机与稳定性']

watch(() => props.resumeId, () => load(), { immediate: true })

async function load() {
  try {
    const url = props.resumeId ? `/api/intros?resumeId=${props.resumeId}` : '/api/intros'
    history.value = await getJSON(url)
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
  streaming.value = true
  content.value = ''
  error.value = ''
  try {
    await postSSE('/api/intros/generate', {
      resumeId: props.resumeId,
      scene: scene.value,
      style: style.value,
      duration: duration.value,
      focus: focus.value
    }, (event, data) => {
      if (event === 'token') {
        content.value += data.text
      } else if (event === 'done') {
        content.value = data.content
        ElMessage.success('已生成并保存')
        load()
      } else if (event === 'error') {
        error.value = data.message
        ElMessage.error(data.message)
      }
    })
  } catch (e) {
    error.value = e.message
    ElMessage.error(e.message)
  } finally {
    streaming.value = false
  }
}

async function copy(text) {
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制到剪贴板')
  } catch (e) {
    ElMessage.error('复制失败，请手动选中复制')
  }
}

async function remove(item) {
  try {
    await deleteJSON(`/api/intros/${item.id}`)
    history.value = history.value.filter(x => x.id !== item.id)
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function restore(item) {
  content.value = item.content
  scene.value = item.scene
  style.value = item.style || style.value
  duration.value = item.duration || duration.value
  focus.value = item.focusArea || focus.value
}
</script>

<template>
  <div class="panel">
  <div class="card">
    <h2>生成自我介绍</h2>
    <p class="desc">
      按场景 + 风格 + 时长 + 重点生成，模型流式输出，边生成边能看到文字
    </p>

    <div class="block-title">面试场景</div>
    <div class="scene-chips">
      <button
        v-for="s in SCENES"
        :key="s.key"
        class="scene"
        :class="{ active: scene === s.key }"
        :title="s.desc"
        @click="scene = s.key"
      >
        {{ s.key }}
      </button>
    </div>

    <div class="row">
      <div class="field">
        <label class="field-label">风格</label>
        <el-select v-model="style" style="width: 100%">
          <el-option v-for="s in STYLES" :key="s" :label="s" :value="s" />
        </el-select>
      </div>
      <div class="field">
        <label class="field-label">时长</label>
        <el-select v-model="duration" style="width: 100%">
          <el-option v-for="d in DURATIONS" :key="d" :label="d" :value="d" />
        </el-select>
      </div>
      <div class="field" style="flex: 1 1 220px">
        <label class="field-label">重点突出</label>
        <el-select v-model="focus" style="width: 100%" allow-create filterable>
          <el-option v-for="f in FOCUSES" :key="f" :label="f" :value="f" />
        </el-select>
      </div>
    </div>

    <div class="actions">
      <el-button type="primary" :loading="streaming" @click="generate">
        {{ streaming ? '生成中…' : '生成自我介绍' }}
      </el-button>
      <el-button v-if="content && !streaming" @click="copy(content)">复制全文</el-button>
      <span class="hint" v-if="content">{{ charCount }} 字</span>
      <span class="hint" v-if="error" style="color: var(--red)">{{ error }}</span>
    </div>

    <p v-if="activeResume" class="hint" style="margin-top: 10px">
      当前简历：<b>{{ activeResume.title }}</b> · 场景：{{ scene }} · {{ duration }}
    </p>

    <div v-if="content" class="intro-box" :class="{ cursor: streaming }" style="margin-top: 14px">{{ content }}</div>
  </div>

  <div class="card">
    <h2>历史版本 <span class="hint">（{{ history.length }}）</span></h2>
    <div v-if="!history.length" class="empty">还没有生成记录</div>
    <div v-for="h in history" :key="h.id" class="history-item">
      <div class="h">
        <span>{{ h.scene }} · {{ h.style }} · {{ h.duration }}</span>
        <span>{{ new Date(h.createdAt).toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' }) }}</span>
      </div>
      <div class="c">{{ h.content }}</div>
      <div style="display: flex; gap: 12px; margin-top: 6px">
        <el-button text size="small" @click="restore(h)">放到编辑区</el-button>
        <el-button text size="small" @click="copy(h.content)">复制</el-button>
        <el-button text size="small" style="color: var(--sub)" @click="remove(h)">删除</el-button>
      </div>
    </div>
  </div>
  </div>
</template>
