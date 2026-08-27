export type MessageStatus = 'pending' | 'sent' | 'failed'

export interface Message {
  id: string
  channelId: string
  senderId: string
  senderName: string
  content: string
  status: MessageStatus
  createdAt: string
}

export interface ChannelSummary {
  channelId: string
  channelName: string
  channelType: 'direct' | 'group'
  lastMessageId: string | null
  lastMessageContent: string | null
  lastMessageAt: string | null
  unreadCount: number
}

export interface MessageSearchResult {
  id: string
  channelId: string
  channelName: string
  senderId: string
  senderName: string
  content: string
  highlightedContent: string
  createdAt: string
}

export interface Citation {
  messageId: string
  channelId: string
  channelName: string
  senderName: string
}

export interface CopilotResult {
  answer: string
  citations: Citation[]
}

export interface UserSummary {
  id: string
  email: string
  fullName: string
  position: string | null
  createdAt: string
}

export interface DirectConversationResult {
  channelId: string
  channelName: string | null
}

export interface LoginResponse {
  userId: string
  accessToken: string
  refreshToken: string
}

export interface MessageEvent {
  type: 'SENT' | 'EDITED' | 'DELETED'
  message: Message | null
  channelId: string
  messageId: string
}
