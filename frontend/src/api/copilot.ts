import { apiClient } from './client'
import type { CopilotResult } from '../types'

export async function askCopilot(query: string): Promise<CopilotResult> {
  const response = await apiClient.post<CopilotResult>('/copilot/ask', { query })
  return response.data
}
