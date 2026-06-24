import { nextTick, ref } from "vue"
import type { SessionItem } from "../session/useSessionList"

export function useSidebarItemTitleEdit(opts: {
  onRename: (session: SessionItem, title: string) => Promise<boolean>
}) {
  const editingSessionId = ref<string | null>(null)
  const editingDraft = ref("")
  const editingOriginalTitle = ref("")
  const editingSaving = ref(false)
  const suppressBlurCommit = ref(false)
  const titleInputRef = ref<HTMLInputElement | null>(null)

  function startEdit(session: SessionItem) {
    if (editingSaving.value) return
    editingSessionId.value = session.id
    editingDraft.value = session.title
    editingOriginalTitle.value = session.title
    nextTick(() => {
      const el = titleInputRef.value
      if (!el) return
      el.focus()
      el.select()
    })
  }

  function endEdit() {
    editingSessionId.value = null
    editingDraft.value = ""
    editingOriginalTitle.value = ""
  }

  function cancelEdit() {
    if (editingSaving.value) return
    endEdit()
  }

  async function commitEdit(session: SessionItem, options?: { alwaysClose?: boolean }) {
    if (editingSaving.value) return
    const next = editingDraft.value.trim()
    if (!next || next === editingOriginalTitle.value.trim()) {
      endEdit()
      return
    }
    editingSaving.value = true
    let ok = false
    try {
      ok = await opts.onRename(session, next)
    } finally {
      editingSaving.value = false
      if (ok || options?.alwaysClose) {
        endEdit()
      }
    }
  }

  function onTitleKeydown(event: KeyboardEvent, session: SessionItem) {
    event.stopPropagation()
    if (event.key === "Enter") {
      if (event.isComposing) return
      event.preventDefault()
      const el = event.target
      if (el instanceof HTMLInputElement) {
        editingDraft.value = el.value
      }
      suppressBlurCommit.value = true
      void commitEdit(session, { alwaysClose: true }).finally(() => {
        suppressBlurCommit.value = false
      })
      return
    }
    if (event.key === "Escape") {
      event.preventDefault()
      cancelEdit()
    }
  }

  function onTitleBlur(session: SessionItem) {
    if (suppressBlurCommit.value) return
    void commitEdit(session)
  }

  function isEditing(sessionId: string) {
    return editingSessionId.value === sessionId
  }

  return {
    editingSessionId,
    editingDraft,
    editingSaving,
    titleInputRef,
    startEdit,
    cancelEdit,
    onTitleKeydown,
    onTitleBlur,
    isEditing,
  }
}
