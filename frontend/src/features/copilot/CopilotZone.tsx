import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useMutation } from '@tanstack/react-query'
import { askCopilot } from '../../api/copilot'
import type { CopilotResult } from '../../types'

interface Exchange {
  query: string
  result: CopilotResult
}

export function CopilotZone() {
  const { t } = useTranslation()
  const [query, setQuery] = useState('')
  const [history, setHistory] = useState<Exchange[]>([])

  const mutation = useMutation({
    mutationFn: askCopilot,
    onSuccess: (result, submittedQuery) => {
      setHistory((prev) => [...prev, { query: submittedQuery, result }])
    },
  })

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const trimmed = query.trim()
    if (!trimmed) {
      return
    }
    mutation.mutate(trimmed)
    setQuery('')
  }

  return (
    <div className="copilot-zone">
      <h2>{t('copilot.heading')}</h2>

      <div className="copilot-history">
        {history.length === 0 && !mutation.isPending && <p className="hint">{t('copilot.empty')}</p>}
        {history.map((exchange, index) => (
          <div key={index} className="copilot-exchange">
            <p className="copilot-question">{exchange.query}</p>
            <p className="copilot-answer">{exchange.result.answer}</p>
            {exchange.result.citations.length > 0 && (
              <div className="copilot-citations">
                <strong>{t('copilot.citations')}:</strong>
                <ul>
                  {exchange.result.citations.map((citation) => (
                    <li key={citation.messageId}>
                      {citation.channelName} — {citation.senderName}
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </div>
        ))}
        {mutation.isPending && <p className="hint">{t('copilot.loading')}</p>}
        {mutation.isError && <p className="hint error">{t('copilot.error')}</p>}
      </div>

      <form className="copilot-form" onSubmit={handleSubmit}>
        <input
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder={t('copilot.placeholder')}
        />
        <button type="submit" disabled={mutation.isPending || !query.trim()}>
          {t('copilot.ask')}
        </button>
      </form>
    </div>
  )
}
