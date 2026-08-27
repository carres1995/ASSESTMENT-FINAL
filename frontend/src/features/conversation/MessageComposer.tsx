import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'

interface Props {
  disabled?: boolean
  onSend: (content: string) => void
}

export function MessageComposer({ disabled, onSend }: Props) {
  const { t } = useTranslation()
  const [content, setContent] = useState('')

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const trimmed = content.trim()
    if (!trimmed) {
      return
    }
    onSend(trimmed)
    setContent('')
  }

  return (
    <form className="message-composer" onSubmit={handleSubmit}>
      <input
        type="text"
        value={content}
        placeholder={t('thread.placeholder')}
        onChange={(event) => setContent(event.target.value)}
        disabled={disabled}
      />
      <button type="submit" disabled={disabled || !content.trim()}>
        {t('thread.send')}
      </button>
    </form>
  )
}
