<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { postSSE, uploadFile, uploadSSE } from '../api'

const props = defineProps({
  activeResume: { type: Object, default: null }
})
const emit = defineEmits(['refresh', 'select'])

const mode = ref('file')
const title = ref('')
const text = ref('')
const fileName = ref('')
const chars = ref(0)
const pages = ref(0)
const usedOcr = ref(false)
const textRef = ref(null)

const analyzing = ref(false)
const liveText = ref('')
const parsed = ref(null)
const parseError = ref('')

// 视觉 OCR 状态
const ocrRunning = ref(false)
const ocrProgress = ref('')
const lastFile = ref(null)

watch(() => props.activeResume, (r) => {
  parsed.value = r && r.parsed ? r.parsed : null
  parseError.value = ''
}, { immediate: true })

const liveChars = computed(() => liveText.value.length)

/** 上传 → 后端抽文本（不调模型，秒回）；图片型 PDF 自动转视觉识别 */
async function doUpload(option) {
  const file = option.file
  lastFile.value = file
  parseError.value = ''
  parsed.value = null
  usedOcr.value = false
  try {
    const res = await uploadFile(file)
    // 浏览器里的 file.name 最可靠：后端返回的文件名若编码异常就用它兜底
    const bad = (s) => !s || s.indexOf('\uFFFD') >= 0
    fileName.value = bad(res.fileName) ? file.name : res.fileName
    title.value = bad(res.title) ? (file.name || '').replace(/\.[^.]+$/, '') : res.title
    pages.value = res.pages || 0

    if (res.needOcr) {
      usedOcr.value = true
      text.value = ''
      chars.value = 0
      ElMessage.info(
        res.type === 'image'
          ? '收到图片，正在用视觉模型识别文字…'
          : `这份 PDF 共 ${res.pages} 页但没有文字层（图片型），已自动切换视觉识别…`
      )
      await runOcr(file)
      if (text.value.trim().length >= 20) await analyze()
      return
    }

    text.value = res.text
    chars.value = res.chars
    ElMessage.success(`已提取 ${res.chars} 字${res.pages ? ' · ' + res.pages + ' 页' : ''}，确认无误后点「AI 识别」`)
  } catch (e) {
    parseError.value = e.message
    ElMessage.error(e.message)
  }
}

/** 视觉 OCR：逐页转录，文字实时填进文本框 */
async function runOcr(file) {
  if (!file) return
  ocrRunning.value = true
  ocrProgress.value = '正在渲染页面…'
  let acc = ''
  try {
    await uploadSSE('/api/resumes/ocr', file, (event, data) => {
      if (event === 'meta') {
        ocrProgress.value = `视觉识别中 · ${data.pages} 页 · ${data.model}`
      } else if (event === 'page') {
        ocrProgress.value = `正在识别第 ${data.index}/${data.total} 页…`
      } else if (event === 'token') {
        acc += data.text
        text.value = acc
        chars.value = acc.length
        scrollTextToEnd()
      } else if (event === 'done') {
        text.value = data.text
        chars.value = data.chars
        ocrProgress.value = `识别完成 · ${data.chars} 字`
        ElMessage.success(`视觉识别完成，共 ${data.chars} 字，可先改错字再分析`)
      } else if (event === 'error') {
        parseError.value = data.message
        ElMessage.error(data.message)
      }
    })
  } catch (e) {
    parseError.value = e.message
    ElMessage.error(e.message)
  } finally {
    ocrRunning.value = false
  }
}

async function scrollTextToEnd() {
  await nextTick()
  const el = textRef.value && (textRef.value.textarea || textRef.value.$el)
  if (el && typeof el.scrollTop === 'number') el.scrollTop = el.scrollHeight
}

async function analyze() {
  if (!text.value || text.value.trim().length < 20) {
    ElMessage.warning('简历内容太短，请上传文件或粘贴更多内容')
    return
  }
  analyzing.value = true
  parseError.value = ''
  liveText.value = ''
  parsed.value = null
  let newId = null

  try {
    await postSSE('/api/resumes/analyze', {
      title: title.value.trim(),
      text: text.value,
      sourceType: mode.value === 'file' ? 'file' : 'text',
      fileName: fileName.value
    }, (event, data) => {
      if (event === 'meta') {
        newId = data.resumeId
      } else if (event === 'token') {
        liveText.value = (liveText.value + data.text).slice(-4000)
      } else if (event === 'done') {
        parsed.value = data.parsed
        ElMessage.success('识别完成，已保存到简历库')
        emit('refresh', data.resumeId || newId)
      } else if (event === 'error') {
        parseError.value = data.message
        ElMessage.error(data.message)
      }
    })
  } catch (e) {
    parseError.value = e.message
    ElMessage.error(e.message)
  } finally {
    analyzing.value = false
  }
}

function useText() {
  mode.value = 'text'
}

const skills = computed(() => (parsed.value && parsed.value.skills) || [])
const projects = computed(() => (parsed.value && parsed.value.projects) || [])
const highlights = computed(() => (parsed.value && parsed.value.highlights) || [])
// 应届生简历模型常返回 "0"，直接显示 0 会让人误解
const yearsText = computed(() => {
  const y = parsed.value && parsed.value.years
  if (y === null || y === undefined || y === '') return '未识别'
  const s = String(y).trim()
  if (/^0(\.0)?\s*年?$/.test(s) || /^(无|暂无|没有)$/.test(s)) return '应届 / 在校'
  return s
})
</script>

<template>
  <div class="panel">
  <div class="card">
    <h2>导入简历</h2>
    <p class="desc">
      服务端解析 PDF、DOCX、TXT、图片截图。图片型 PDF（扫描件 / 打印成图片）会自动切到视觉模型 OCR 识别。
    </p>

    <div class="mode-switch">
      <button :class="{ active: mode === 'file' }" @click="mode = 'file'">上传文件</button>
      <button :class="{ active: mode === 'text' }" @click="mode = 'text'">粘贴文本</button>
    </div>

    <div v-if="mode === 'file'" class="field">
      <el-upload drag :show-file-list="false" :http-request="doUpload" accept=".pdf,.docx,.txt,.md,.png,.jpg,.jpeg">
        <div style="font-size: 28px">📄</div>
        <div style="font-size: 13.5px; margin-top: 4px">把简历拖到这里，或点击选择</div>
        <div class="hint" style="margin-top: 2px">PDF / DOCX / TXT / 图片 · 单文件 ≤ 20MB</div>
      </el-upload>
      <div v-if="fileName" class="hint" style="margin-top: 8px">
        已选择：<b>{{ fileName }}</b> · {{ chars }} 字<span v-if="pages"> · {{ pages }} 页</span>
        <span v-if="usedOcr" class="ocr-badge">视觉识别</span>
      </div>
      <div v-if="ocrRunning" class="hint ocr-progress">
        <span class="spinner"></span>{{ ocrProgress }}（约 30-60 秒，文字会实时填入下方）
      </div>
      <div v-else-if="ocrProgress && usedOcr" class="hint ocr-progress done">✓ {{ ocrProgress }}</div>
    </div>

    <div class="field">
      <label class="field-label">简历标题（便于区分多份简历）</label>
      <el-input v-model="title" placeholder="例如：Java后端-顾宇峰" />
    </div>

    <div class="field">
      <label class="field-label">
        简历内容
        <span v-if="mode === 'file'" class="hint">（识别结果，可直接改错字后再分析）</span>
      </label>
      <el-input ref="textRef" v-model="text" type="textarea" :rows="10" placeholder="把简历文本粘贴到这里……" />
    </div>

    <div class="actions">
      <el-button type="primary" :loading="analyzing || ocrRunning" :disabled="ocrRunning" @click="analyze">
        {{ ocrRunning ? '视觉识别中…' : (analyzing ? 'AI 识别中…' : 'AI 识别简历') }}
      </el-button>
      <el-button v-if="lastFile && usedOcr" text @click="runOcr(lastFile)">重新视觉识别</el-button>
      <el-button v-if="mode === 'file'" text @click="useText">没有文件？改用粘贴</el-button>
      <span class="hint" v-if="analyzing">已接收 {{ liveChars }} 字 · 流式输出中</span>
      <span class="hint" v-else-if="parseError" style="color: var(--red)">{{ parseError }}</span>
    </div>

    <div v-if="liveText" class="live">
      <div class="live-head"><span>AI 实时输出</span><span>{{ liveChars }} chars</span></div>{{ liveText }}
    </div>
  </div>

  <div v-if="parsed" class="card">
    <h2>识别结果</h2>
    <p class="desc">已存入简历库，可在题库和自我介绍里直接使用</p>

    <div class="kv">
      <div><b>姓名</b>{{ parsed.name || '未识别' }}</div>
      <div><b>目标岗位</b>{{ parsed.target_role || '未识别' }}</div>
      <div><b>工作年限</b>{{ yearsText }}</div>
      <div><b>教育</b>{{ parsed.education || '未识别' }}</div>
    </div>

    <div v-if="parsed.summary" class="q-answer" style="margin-bottom: 14px">{{ parsed.summary }}</div>

    <template v-if="skills.length">
      <div class="block-title">技能栈</div>
      <div class="tags"><span v-for="s in skills" :key="s" class="tag">{{ s }}</span></div>
    </template>

    <template v-if="projects.length">
      <div class="block-title">项目经历</div>
      <div v-for="(p, i) in projects" :key="i" class="proj">
        <div class="n">{{ p.name }}</div>
        <div class="d">{{ p.desc }}</div>
        <div class="t" v-if="p.tech">{{ p.tech }}</div>
      </div>
    </template>

    <template v-if="highlights.length">
      <div class="block-title">核心亮点</div>
      <div v-for="(h, i) in highlights" :key="i" class="bullet">{{ h }}</div>
    </template>
  </div>

  <div v-else-if="activeResume && !analyzing" class="card">
    <div class="empty">
      这份简历还没有结构化结果，点上面的「AI 识别简历」重新分析一次
    </div>
  </div>
  </div>
</template>
