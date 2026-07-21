<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { generateNovel, type GenerateNovelResp } from '@/api/novel'

const outlineId = ref('')
const chapterNo = ref<number>(1)
const prompt = ref('')

const loading = ref(false)
const result = ref<GenerateNovelResp | null>(null)

async function onGenerate() {
  if (!outlineId.value) {
    ElMessage.warning('请输入大纲 ID')
    return
  }
  loading.value = true
  result.value = null
  try {
    result.value = await generateNovel({
      outlineId: outlineId.value,
      chapterNo: chapterNo.value,
      prompt: prompt.value || undefined,
    })
    ElMessage.success('生成成功')
  } catch {
    // 拦截器已经提示过错误
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="generate">
    <el-card>
      <template #header><span>小说章节生成</span></template>

      <el-form label-width="100px" :model="{ outlineId, chapterNo, prompt }">
        <el-form-item label="大纲 ID">
          <el-input v-model="outlineId" placeholder="例如：outline-blackcat-001" clearable />
        </el-form-item>

        <el-form-item label="章节号">
          <el-input-number v-model="chapterNo" :min="1" :max="9999" />
        </el-form-item>

        <el-form-item label="提示词">
          <el-input
            v-model="prompt"
            type="textarea"
            :rows="4"
            placeholder="可选：覆盖默认提示词"
          />
        </el-form-item>

        <el-form-item>
          <el-button type="primary" :loading="loading" @click="onGenerate">
            开始生成
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card v-if="result" class="result">
      <template #header>
        <div class="result-header">
          <span>生成结果：{{ result.title }}</span>
          <el-tag v-if="result.usage" size="small" type="info">
            tokens: {{ result.usage.totalTokens }}
          </el-tag>
        </div>
      </template>
      <pre class="content">{{ result.content }}</pre>
    </el-card>
  </div>
</template>

<style scoped>
.generate {
  max-width: 960px;
  margin: 0 auto;
}
.result {
  margin-top: 16px;
}
.result-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.content {
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  background: #fafafa;
  padding: 12px;
  border-radius: 6px;
  max-height: 480px;
  overflow: auto;
}
</style>