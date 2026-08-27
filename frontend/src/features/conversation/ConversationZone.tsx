import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ChannelList } from './ChannelList'
import { MessageThread } from './MessageThread'

export function ConversationZone() {
  const { t } = useTranslation()
  const [selectedChannelId, setSelectedChannelId] = useState<string | null>(null)

  return (
    <div className="conversation-zone">
      <ChannelList selectedChannelId={selectedChannelId} onSelect={setSelectedChannelId} />
      {selectedChannelId ? (
        <MessageThread channelId={selectedChannelId} />
      ) : (
        <div className="thread-placeholder">
          <p>{t('thread.selectChannel')}</p>
        </div>
      )}
    </div>
  )
}
