<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getJSON, deleteJSON, getApiKey, setApiKey } from './api'
import ResumePanel from './components/ResumePanel.vue'
import QuestionPanel from './components/QuestionPanel.vue'
import IntroPanel from './components/IntroPanel.vue'

const tab = ref('resume')
const resumes = ref([])
const activeId = ref(null)
const health = ref({ ok: false, model: '' })
const keySet = ref(false)
const keyDialog = ref(false)
const keyInput = ref('')

const activeResume = computed(() => resumes.value.find(r => r.id === activeId.value) || null)
const pipelineText = computed(() => health.value.storage === 'sqlite'
  ? '文件在服务端解析 → 调 GLM-4.6 → SSE 逐字回传，数据存在云端 SQLite。'
  : '文件在后端用 PDFBox / POI 解析 → Spring AI 调 GLM-4.6 → SSE 逐字回传。')

function fmt(iso) {
  if (!iso) return ''
  const d = new Date(iso)
  return d.toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
}

async function loadHealth() {
  try {
    health.value = await getJSON('/api/ping')
    keySet.value = !!(health.value && health.value.keyConfigured) || !!getApiKey()
  } catch (e) {
    health.value = { ok: false, model: '' }
  }
}

function openKeyDialog() {
  keyInput.value = getApiKey()
  keyDialog.value = true
}

function saveKey() {
  setApiKey(keyInput.value)
  keyDialog.value = false
  ElMessage.success('API Key 已保存到本机浏览器')
  loadHealth()
}

async function loadResumes(preferId) {
  try {
    resumes.value = await getJSON('/api/resumes')
    if (preferId) activeId.value = preferId
    else if (!activeId.value && resumes.value.length) activeId.value = resumes.value[0].id
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function select(id) {
  activeId.value = id
}

async function remove(r) {
  try {
    await ElMessageBox.confirm(`删除「${r.title}」会同时删掉它的题目和自我介绍，确定？`, '删除简历', {
      confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning'
    })
  } catch (e) {
    return
  }
  try {
    await deleteJSON(`/api/resumes/${r.id}`)
    if (activeId.value === r.id) activeId.value = null
    await loadResumes()
    ElMessage.success('已删除')
  } catch (e) {
    ElMessage.error(e.message)
  }
}

onMounted(async () => {
  await loadHealth()
  await loadResumes()
})
</script>

<template>
  <header class="hd">
    <div class="brand">
      <div class="logo">🎯</div>
      <div>
        <h1>简历面试通</h1>
        <p>GLM 流式版 · 简历识别 / 技术面考点 / 四场景自我介绍</p>
      </div>
    </div>
    <div class="hd-meta">
      <span class="pill">
        <span class="dot" :class="{ bad: !health.ok }"></span>
        {{ health.ok ? '模型服务已连接 · ' + health.model : '后端未连接' }}
      </span>
      <button class="pill key-pill" @click="openKeyDialog">
        <span class="dot" :class="{ bad: !keySet }"></span>
        {{ keySet ? 'API Key 已设置' : '设置 API Key' }}
      </button>
      <span class="pill">{{ health.storage === 'sqlite' ? 'SQLite · 云端版' : 'MySQL · interview_desk' }}</span>
    </div>
  </header>

  <div class="workspace">
    <aside class="side">
      <div class="card">
        <h2>我的简历库 <span class="hint">（{{ resumes.length }}）</span></h2>
        <p class="desc">点击切换当前分析对象</p>
        <div v-if="!resumes.length" class="empty">还没有简历<br />先在右侧上传或粘贴</div>
        <div
          v-for="r in resumes"
          :key="r.id"
          class="resume-item"
          :class="{ active: r.id === activeId }"
          @click="select(r.id)"
        >
          <button class="rm" title="删除" @click.stop="remove(r)">×</button>
          <div class="t">{{ r.title }}</div>
          <div class="m">
            <span>{{ r.charCount || 0 }} 字</span>
            <span>{{ fmt(r.createdAt) }}</span>
          </div>
        </div>
      </div>
      <div class="card">
        <h2>链路说明</h2>
        <p class="desc" style="margin-bottom: 0">{{ pipelineText }}</p>
      </div>
    </aside>

    <main>
      <div class="tabs">
        <button class="tab" :class="{ active: tab === 'resume' }" @click="tab = 'resume'">📄 简历识别</button>
        <button class="tab" :class="{ active: tab === 'questions' }" @click="tab = 'questions'">🎯 技术面题库</button>
        <button class="tab" :class="{ active: tab === 'intro' }" @click="tab = 'intro'">💬 自我介绍</button>
      </div>

      <ResumePanel
        v-show="tab === 'resume'"
        :active-resume="activeResume"
        @refresh="loadResumes"
        @select="select"
      />
      <QuestionPanel
        v-show="tab === 'questions'"
        :resume-id="activeId"
        :active-resume="activeResume"
        @need-resume="tab = 'resume'"
      />
      <IntroPanel
        v-show="tab === 'intro'"
        :resume-id="activeId"
        :active-resume="activeResume"
        @need-resume="tab = 'resume'"
      />
    </main>
  </div>

  <el-dialog v-model="keyDialog" title="设置智谱 GLM API Key" width="460px">
    <p class="hint" style="margin-top: 0">
      在线版不预置任何人的 Key。请填入你自己的智谱 API Key，它只会保存在当前浏览器，并随请求发给本站后端用于调用模型。
    </p>
    <el-input v-model="keyInput" type="password" show-password placeholder="粘贴你的 API Key" />
    <template #footer>
      <el-button @click="keyDialog = false">取消</el-button>
      <el-button type="primary" @click="saveKey">保存</el-button>
    </template>
  </el-dialog>
</template>
