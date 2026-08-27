import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { listChannels, startDirectConversation } from '../../api/channels'
import { NewConversationPanel } from './NewConversationPanel'

interface Props {
  selectedChannelId: string | null
  onSelect: (channelId: string) => void
}

export function ChannelList({ selectedChannelId, onSelect }: Props) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [pickerOpen, setPickerOpen] = useState(false)
  const { data, isLoading, isError } = useQuery({
    queryKey: ['channels'],
    queryFn: listChannels,
    refetchInterval: 15_000,
  })

  const startConversation = useMutation({
    mutationFn: startDirectConversation,
    onSuccess: async (result) => {
      await queryClient.invalidateQueries({ queryKey: ['channels'] })
      onSelect(result.channelId)
      setPickerOpen(false)
    },
  })

  return (
    <aside className="channel-list">
      <div className="channel-list-header">
        <h2>{t('channels.heading')}</h2>
        <button
          type="button"
          className="new-conversation-button"
          onClick={() => setPickerOpen((open) => !open)}
        >
          + {t('channels.newConversation')}
        </button>
      </div>

      {pickerOpen && (
        <NewConversationPanel
          onStart={(userId) => startConversation.mutate(userId)}
          onClose={() => setPickerOpen(false)}
        />
      )}

      {isLoading && <p className="hint">{t('channels.loading')}</p>}
      {isError && <p className="hint error">{t('channels.error')}</p>}
      {!isLoading && !isError && data?.length === 0 && (
        <p className="hint">{t('channels.empty')}</p>
      )}
      <ul>
        {data?.map((channel) => (
          <li key={channel.channelId}>
            <button
              className={channel.channelId === selectedChannelId ? 'channel-item active' : 'channel-item'}
              onClick={() => onSelect(channel.channelId)}
            >
              <span className="channel-name">{channel.channelName}</span>
              <span className="channel-preview">
                {channel.lastMessageContent ?? t('channels.noMessages')}
              </span>
              {channel.unreadCount > 0 && <span className="unread-badge">{channel.unreadCount}</span>}
            </button>
          </li>
        ))}
      </ul>
    </aside>
  )
}
