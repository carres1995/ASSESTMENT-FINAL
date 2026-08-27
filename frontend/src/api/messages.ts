import { apiClient } from './client'
import type { Message, MessageSearchResult } from '../types'

export interface Cursor {
  cursorCreatedAt?: string
  cursorId?: string
}

export async function fetchHistory(channelId: string, cursor?: Cursor, limit = 30): Promise<Message[]> {
  const response = await apiClient.get<Message[]>(`/channels/${channelId}/messages`, {
    params: { ...cursor, limit },
  })
  return response.data
}

export async function sendMessage(channelId: string, content: string): Promise<Message> {
  const response = await apiClient.post<Message>(`/channels/${channelId}/messages`, { content })
  return response.data
}

export async function editMessage(channelId: string, messageId: string, content: string): Promise<Message> {
  const response = await apiClient.patch<Message>(`/channels/${channelId}/messages/${messageId}`, { content })
  return response.data
}

export async function deleteMessage(channelId: string, messageId: string): Promise<void> {
  await apiClient.delete(`/channels/${channelId}/messages/${messageId}`)
}

export async function searchMessages(query: string, cursor?: Cursor, limit = 30): Promise<MessageSearchResult[]> {
  const response = await apiClient.get<MessageSearchResult[]>('/messages/search', {
    params: { q: query, ...cursor, limit },
  })
  return response.data
}
