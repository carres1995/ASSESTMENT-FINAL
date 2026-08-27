import { apiClient } from './client'
import type { ChannelSummary, DirectConversationResult } from '../types'

export async function listChannels(): Promise<ChannelSummary[]> {
  const response = await apiClient.get<ChannelSummary[]>('/channels')
  return response.data
}

export async function addChannelMember(channelId: string, userId: string): Promise<void> {
  await apiClient.post(`/channels/${channelId}/members`, { userId })
}

export async function startDirectConversation(peerUserId: string): Promise<DirectConversationResult> {
  const response = await apiClient.post<DirectConversationResult>('/channels/direct', { peerUserId })
  return response.data
}
