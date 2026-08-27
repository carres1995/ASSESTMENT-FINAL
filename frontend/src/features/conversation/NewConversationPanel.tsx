import { useTranslation } from 'react-i18next'
import { useQuery } from '@tanstack/react-query'
import { listUsers } from '../../api/users'

interface Props {
  onStart: (userId: string) => void
  onClose: () => void
}

export function NewConversationPanel({ onStart, onClose }: Props) {
  const { t } = useTranslation()
  const { data, isLoading, isError } = useQuery({ queryKey: ['users'], queryFn: listUsers })

  return (
    <div className="new-conversation-panel">
      <div className="new-conversation-header">
        <h3>{t('channels.newConversation')}</h3>
        <button
          type="button"
          className="close-button"
          onClick={onClose}
          aria-label={t('thread.cancel')}
        >
          ×
        </button>
      </div>

      {isLoading && <p className="hint">{t('channels.loadingUsers')}</p>}
      {isError && <p className="hint error">{t('channels.usersError')}</p>}
      {!isLoading && !isError && data?.length === 0 && (
        <p className="hint">{t('channels.noUsers')}</p>
      )}

      <ul className="user-picker-list">
        {data?.map((user) => (
          <li key={user.id}>
            <button type="button" className="user-picker-item" onClick={() => onStart(user.id)}>
              <span className="user-name">{user.fullName}</span>
              {user.position && <span className="user-position">{user.position}</span>}
            </button>
          </li>
        ))}
      </ul>
    </div>
  )
}
