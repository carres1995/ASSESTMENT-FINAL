import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Message } from '../../types'

interface Props {
  message: Message
  isOwn: boolean
  onEdit: (messageId: string, content: string) => void
  onDelete: (messageId: string) => void
  onRetry?: (message: Message) => void
}

export function MessageBubble({ message, isOwn, onEdit, onDelete, onRetry }: Props) {
  const { t } = useTranslation()
  const [editing, setEditing] = useState(false)
  const [draft, setDraft] = useState(message.content)

  function saveEdit() {
    const trimmed = draft.trim()
    if (trimmed && trimmed !== message.content) {
      onEdit(message.id, trimmed)
    }
    setEditing(false)
  }

  return (
    <div className={`message-bubble ${isOwn ? 'own' : ''} status-${message.status}`}>
      <div className="message-meta">
        <span className="sender">{message.senderName}</span>
        <time>{new Date(message.createdAt).toLocaleTimeString()}</time>
      </div>

      {editing ? (
        <div className="message-edit">
          <input value={draft} onChange={(event) => setDraft(event.target.value)} autoFocus />
          <button onClick={saveEdit}>{t('thread.save')}</button>
          <button onClick={() => setEditing(false)}>{t('thread.cancel')}</button>
        </div>
      ) : (
        <p className="message-content">{message.content}</p>
      )}

      {message.status === 'pending' && <span className="status-hint">{t('thread.statusPending')}</span>}
      {message.status === 'failed' && (
        <button className="status-hint failed" onClick={() => onRetry?.(message)}>
          {t('thread.statusFailed')}
        </button>
      )}

      {isOwn && !editing && message.status === 'sent' && (
        <div className="message-actions">
          <button onClick={() => setEditing(true)}>{t('thread.edit')}</button>
          <button onClick={() => onDelete(message.id)}>{t('thread.delete')}</button>
        </div>
      )}
    </div>
  )
}
