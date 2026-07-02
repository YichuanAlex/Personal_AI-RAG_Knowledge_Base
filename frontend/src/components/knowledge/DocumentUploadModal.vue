<script setup lang="ts">
import { Z } from '@/constants/zIndex'
import { C } from '@/theme/colors'
import { useKnowledgeUpload } from '@/composables/useKnowledgeUpload'
import { X, Upload } from 'lucide-vue-next'

const emit = defineEmits<{ close: []; success: [] }>()

const { uploading, title, collection, content, submit } = useKnowledgeUpload(() => {
  emit('success')
  emit('close')
})
</script>

<template>
  <Teleport to="body">
    <div
      :style="{
        position: 'fixed', inset: 0, zIndex: Z.modal,
        background: 'rgba(0,0,0,0.3)', display: 'flex',
        alignItems: 'center', justifyContent: 'center',
      }"
      @click.self="emit('close')"
    >
      <div
        :style="{
          background: C.panel, borderRadius: '12px', width: '560px',
          maxHeight: '80vh', display: 'flex', flexDirection: 'column',
          boxShadow: C.shadow,
        }"
      >
        <!-- Header -->
        <div :style="{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '20px 24px 12px' }">
          <h3 :style="{ margin: 0, fontSize: '16px', fontWeight: 600, color: C.text }">上传文档</h3>
          <button :style="{ border: 'none', background: 'none', cursor: 'pointer', color: C.textMute }" @click="emit('close')">
            <X :size="18" />
          </button>
        </div>

        <!-- Body -->
        <div :style="{ padding: '0 24px 20px', display: 'flex', flexDirection: 'column', gap: '14px' }">
          <div :style="{ display: 'flex', flexDirection: 'column', gap: '4px' }">
            <label :style="{ fontSize: '12px', color: C.textDim }">标题（选填）</label>
            <input
              v-model="title"
              placeholder="缺省取首行或 untitled"
              :style="{
                padding: '8px 10px', fontSize: '13px', border: `1px solid ${C.border}`,
                borderRadius: '6px', background: C.panel, color: C.text,
              }"
            />
          </div>
          <div :style="{ display: 'flex', flexDirection: 'column', gap: '4px' }">
            <label :style="{ fontSize: '12px', color: C.textDim }">知识库（选填，默认 default）</label>
            <input
              v-model="collection"
              placeholder="default"
              :style="{
                padding: '8px 10px', fontSize: '13px', border: `1px solid ${C.border}`,
                borderRadius: '6px', background: C.panel, color: C.text,
              }"
            />
          </div>
          <div :style="{ display: 'flex', flexDirection: 'column', gap: '4px' }">
            <label :style="{ fontSize: '12px', color: C.textDim }">内容 <span :style="{ color: C.danger }">*</span>（Markdown / 纯文本）</label>
            <textarea
              v-model="content"
              placeholder="粘贴 Markdown 或纯文本内容…"
              :style="{
                padding: '10px', fontSize: '13px', border: `1px solid ${C.border}`,
                borderRadius: '6px', background: C.panel, color: C.text,
                minHeight: '200px', resize: 'vertical', fontFamily: 'monospace',
              }"
            />
          </div>
        </div>

        <!-- Footer -->
        <div :style="{ padding: '12px 24px 20px', display: 'flex', justifyContent: 'flex-end', gap: '8px' }">
          <button
            class="btn-cancel"
            :style="{
              padding: '7px 16px', borderRadius: '6px', fontSize: '13px',
              border: `1px solid ${C.border}`, background: C.panel, color: C.textDim, cursor: 'pointer',
            }"
            @click="emit('close')"
          >取消</button>
          <button
            class="btn-submit"
            :style="{
              padding: '7px 16px', borderRadius: '6px', fontSize: '13px',
              border: 'none', background: C.accent, color: C.onDark, cursor: 'pointer',
              opacity: uploading ? 0.6 : 1,
            }"
            @click="submit"
            :disabled="uploading"
          >
            <Upload :size="14" :style="{ marginRight: '4px', verticalAlign: 'middle' }" />
            {{ uploading ? '摄入中…' : '摄入' }}
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
