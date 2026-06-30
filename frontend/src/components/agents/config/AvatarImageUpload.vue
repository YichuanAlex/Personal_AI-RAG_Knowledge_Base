<script setup lang="ts">
import { computed, ref } from 'vue'
import { Upload } from '@element-plus/icons-vue'
import { ElButton, ElIcon, ElMessage } from 'element-plus'
import {
  AVATAR_ACCEPT,
  AVATAR_FORMAT_LABELS,
  avatarInitialFromName,
  buildLetterAvatarStyle,
  resolveAvatarDisplayUrl,
  validateAvatarFile,
} from '@/utils/avatarIcon'

const props = withDefaults(defineProps<{
  avatarUrl?: string | null
  initial?: string
  heading?: string
  description?: string
  readonly?: boolean
  uploading?: boolean
}>(), {
  heading: '分身头像',
  description: '上传后将写入 .agent/person/，并在列表与会话中展示。',
  readonly: false,
  uploading: false,
})

const emit = defineEmits<{
  upload: [file: File]
}>()

const displayUrl = computed(() => resolveAvatarDisplayUrl(props.avatarUrl))
const formatHint = computed(() => `${AVATAR_FORMAT_LABELS.join(' · ')} · 256×256 · 最大 2MB`)
const placeholderStyle = computed(() => buildLetterAvatarStyle(props.initial || 'A'))
const initial = computed(() => avatarInitialFromName(props.initial, props.initial))

const fileInputRef = ref<HTMLInputElement | null>(null)
const dragOver = ref(false)

function triggerPick() {
  if (props.readonly || props.uploading) return
  fileInputRef.value?.click()
}

function ingestFile(file: File | undefined) {
  if (!file || props.readonly || props.uploading) return
  const error = validateAvatarFile(file)
  if (error) {
    ElMessage.warning(error)
    return
  }
  emit('upload', file)
}

function handleFileInput(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  ingestFile(file)
}

function handleDrop(event: DragEvent) {
  dragOver.value = false
  ingestFile(event.dataTransfer?.files?.[0])
}
</script>

<template>
  <section class="avatar-upload-panel">
    <div
      class="avatar-dropzone"
      :class="{
        'is-dragover': dragOver,
        'has-image': !!displayUrl,
        'is-readonly': readonly,
        'is-uploading': uploading,
      }"
      role="button"
      tabindex="0"
      :aria-label="displayUrl ? '替换头像' : '上传头像'"
      @click="triggerPick"
      @keydown.enter.prevent="triggerPick"
      @keydown.space.prevent="triggerPick"
      @dragover.prevent="!readonly && (dragOver = true)"
      @dragleave.prevent="dragOver = false"
      @drop.prevent="handleDrop"
    >
      <div class="avatar-preview" :style="displayUrl ? undefined : placeholderStyle">
        <img v-if="displayUrl" :src="displayUrl" alt="头像预览" class="avatar-preview-img" />
        <span v-else class="avatar-preview-letter">{{ initial }}</span>
      </div>

      <div class="avatar-copy">
        <div class="avatar-copy-head">
          <h3 class="avatar-heading">{{ heading }}</h3>
          <div v-if="!readonly" class="avatar-actions" @click.stop>
            <ElButton size="small" type="primary" plain :loading="uploading" @click="triggerPick">
              {{ displayUrl ? '更换' : '上传' }}
            </ElButton>
          </div>
        </div>
        <p class="avatar-prompt">
          <ElIcon class="prompt-icon" :size="14"><Upload /></ElIcon>
          <span>{{ readonly ? '只读，不可修改头像' : displayUrl ? '拖拽或点击替换头像' : '拖拽图片到此处，或点击选择' }}</span>
        </p>
        <p class="avatar-meta">
          <span class="avatar-specs">{{ formatHint }}</span>
          <span class="meta-sep" aria-hidden="true">·</span>
          <span class="avatar-desc">{{ description }}</span>
        </p>
      </div>
    </div>

    <input
      ref="fileInputRef"
      type="file"
      :accept="AVATAR_ACCEPT"
      hidden
      @change="handleFileInput"
    />
  </section>
</template>

<style scoped>
.avatar-upload-panel {
  --avatar-preview-size: 52px;
}

.avatar-dropzone {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 12px 14px;
  border: 1.5px dashed var(--el-border-color);
  border-radius: 12px;
  background: var(--el-fill-color-blank);
  cursor: pointer;
  transition:
    border-color 0.2s ease,
    background-color 0.2s ease,
    box-shadow 0.2s ease;
}

.avatar-dropzone.is-readonly,
.avatar-dropzone.is-uploading {
  cursor: default;
}

.avatar-dropzone:not(.is-readonly):hover,
.avatar-dropzone.is-dragover {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
  box-shadow: 0 0 0 3px var(--el-color-primary-light-9);
}

.avatar-preview {
  display: flex;
  width: var(--avatar-preview-size);
  height: var(--avatar-preview-size);
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  border: 2px solid var(--el-bg-color);
  border-radius: 12px;
  box-shadow:
    0 2px 8px rgba(15, 23, 42, 0.08),
    inset 0 0 0 1px var(--el-border-color-lighter);
  color: #fff;
  font-size: 20px;
  font-weight: 700;
}

.avatar-preview-img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.avatar-copy {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.avatar-copy-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.avatar-heading {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.avatar-prompt {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.prompt-icon {
  color: var(--el-color-primary);
}

.avatar-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.avatar-desc {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
